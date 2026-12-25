package main.java.net.osmand.osmandapidemo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tasker-supplied, read-only reference points. Never opens a database. */
public final class KnownGoodReferenceSnapshot {
    public static final int MAX_POINTS = 20000;
    public static final int MAX_BATCH_MEMBERS = 96;
    private static final int MAX_GROUP_MEMBERS = 16;
    private static final int MAX_LINE = 32768;

    public static final class Point {
        public final long id;
        public final String address, verifiedBy, verifiedDate;
        public final List<String> aliases;
        public final double lat, lon;
        Point(long id, String address, double lat, double lon, String verifiedBy, String verifiedDate, List<String> aliases) {
            this.id=id; this.address=address; this.lat=lat; this.lon=lon;
            this.verifiedBy=verifiedBy; this.verifiedDate=verifiedDate; this.aliases=aliases;
        }
    }
    public static final class Group {
        public final List<Point> points=new ArrayList<>();
        Group(Point p) { points.add(p); }
        public Point first() { return points.get(0); }
    }
    public static final class Batch {
        public final List<Group> groups=new ArrayList<>();
        public int members;
    }

    private static String line(BufferedReader r) throws IOException {
        StringBuilder b=new StringBuilder();
        int ch;
        while ((ch=r.read())!=-1) {
            if(ch=='\n') return b.toString();
            if(ch=='\r' || b.length()>=MAX_LINE) throw new IOException("Invalid reference snapshot line");
            b.append((char)ch);
        }
        return b.length()==0?null:b.toString();
    }
    private static void require(boolean ok,String error) throws IOException {
        if(!ok)throw new IOException(error);
    }

    /** Header: KGR1 TAB request ID TAB count. Rows: ID, latitude, longitude, URL-encoded address/source/date, pipe-separated URL-encoded aliases. */
    public static List<Point> read(Reader source,String requestId,int expected) throws IOException {
        require(expected>=0&&expected<=MAX_POINTS,"Invalid known-good count");
        require(requestId!=null&&requestId.matches("[A-Za-z0-9_-]{16,100}"),"Invalid snapshot request ID");
        BufferedReader r=new BufferedReader(source);
        String header=line(r);
        require(header!=null,"Empty known-good snapshot");
        String[] h=header.split("\t",-1);
        require(h.length==3&&h[0].equals("KGR1")&&h[1].equals(requestId)&&h[2].equals(Integer.toString(expected)),"Snapshot header does not match request");
        List<Point> out=new ArrayList<>(expected);
        long previous=0;
        for(int i=0;i<expected;i++) {
            String row=line(r);
            require(row!=null,"Truncated known-good snapshot");
            String[] f=row.split("\t",-1);
            require(f.length==7,"Invalid known-good row");
            try {
                long id=Long.parseLong(f[0]);
                double lat=Double.parseDouble(f[1]), lon=Double.parseDouble(f[2]);
                String address=URLDecoder.decode(f[3],"UTF-8");
                require(id>previous,"Duplicate or unordered known-good ID");
                require(finite(lat)&&finite(lon)&&lat>=-90&&lat<=90&&lon>=-180&&lon<=180,"Invalid known-good coordinate");
                require(address.trim().length()>0&&address.length()<=500,"Invalid known-good address");
                require(address.indexOf('\n')<0&&address.indexOf('\r')<0&&address.indexOf('\t')<0,"Invalid known-good address control character");
                String verifiedBy=URLDecoder.decode(f[4],"UTF-8"), verifiedDate=URLDecoder.decode(f[5],"UTF-8");
                require(verifiedBy.length()<=500&&verifiedDate.length()<=500,"Invalid known-good verification metadata");
                List<String> aliases=new ArrayList<>();
                if(!f[6].isEmpty()) {
                    String[] encoded=f[6].split("\\|",-1);
                    require(encoded.length<=64,"Too many known-good aliases");
                    for(String part:encoded) {
                        String alias=URLDecoder.decode(part,"UTF-8");
                        require(alias.trim().length()>0&&alias.length()<=500&&alias.indexOf('\n')<0&&alias.indexOf('\r')<0&&alias.indexOf('\t')<0,"Invalid alias");
                        aliases.add(alias);
                    }
                }
                out.add(new Point(id,address,lat,lon,verifiedBy,verifiedDate,aliases));previous=id;
            } catch(IllegalArgumentException ex) { throw new IOException("Malformed known-good row",ex); }
        }
        require(line(r)==null,"Unexpected trailing known-good rows");
        return out;
    }
    private static boolean finite(double x){return !Double.isNaN(x)&&!Double.isInfinite(x);}
    private static double meters(Point a,Point b) {
        double y=Math.toRadians(b.lat-a.lat),x=Math.toRadians(b.lon-a.lon);
        double q=Math.sin(y/2)*Math.sin(y/2)+Math.cos(Math.toRadians(a.lat))*Math.cos(Math.toRadians(b.lat))*Math.sin(x/2)*Math.sin(x/2);
        return 6371000*2*Math.asin(Math.sqrt(Math.min(1,Math.max(0,q))));
    }
    private static boolean office(Point p){return p.lat>=41&&p.lat<=44&&p.lon>=-74&&p.lon<=-69;}
    private static String cell(long y,long x){return y+":"+x;}

    /** Same all-members-within-radius rule as the existing review; grid avoids quadratic scan.
        Outside the office region every location remains a separate point. */
    public static List<Batch> batches(List<Point> points,boolean stack,double requestedRadius) {
        double radius=Math.min(1000,Math.max(0,requestedRadius));
        List<Group> groups=new ArrayList<>();
        Map<String,List<Group>> grid=new HashMap<>();
        for(Point p:points) {
            Group found=null;
            boolean combine=stack&&radius>0&&office(p);
            long yy=0,xx=0;
            if(combine) {
                yy=(long)Math.floor(p.lat/(radius/100000.0));
                xx=(long)Math.floor(p.lon/(radius/70000.0));
                search: for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    List<Group> nearby=grid.get(cell(yy+dy,xx+dx));
                    if(nearby==null)continue;
                    for(Group g:nearby){
                        if(g.points.size()>=MAX_GROUP_MEMBERS)continue;
                        boolean close=true;
                        for(Point other:g.points)if(meters(p,other)>radius){close=false;break;}
                        if(close){found=g;break search;}
                    }
                }
            }
            if(found==null) {
                found=new Group(p);groups.add(found);
                if(combine) {
                    String key=cell(yy,xx);
                    List<Group> nearby=grid.get(key);if(nearby==null){nearby=new ArrayList<>();grid.put(key,nearby);}
                    nearby.add(found);
                }
            }else found.points.add(p);
        }
        List<Batch> batches=new ArrayList<>();
        Batch current=new Batch();
        for(Group g:groups){
            if(current.members+g.points.size()>MAX_BATCH_MEMBERS){batches.add(current);current=new Batch();}
            current.groups.add(g);current.members+=g.points.size();
        }
        if(current.members>0)batches.add(current);
        return batches;
    }
}
