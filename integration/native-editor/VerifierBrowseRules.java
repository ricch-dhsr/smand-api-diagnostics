package main.java.net.osmand.osmandapidemo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Display association only, never an address-identity or approval rule. */
public final class VerifierBrowseRules {
    private static final Pattern ID=Pattern.compile("^MassGIS\\s+[^#]*?#(\\d+)(?:\\b|$)",Pattern.CASE_INSENSITIVE);
    public static long massgisId(String label) {
        if(label==null)return 0;
        Matcher m=ID.matcher(label);
        if(!m.find())return 0;
        try{return Long.parseLong(m.group(1));}catch(NumberFormatException e){return 0;}
    }
    public static boolean sameRecord(long id,long expected,double lat,double lon,double dbLat,double dbLon) {
        if(id<=0||id!=expected||!Double.isFinite(lat)||!Double.isFinite(lon)||!Double.isFinite(dbLat)||!Double.isFinite(dbLon))return false;
        if(Math.abs(lat)>90||Math.abs(dbLat)>90||Math.abs(lon)>180||Math.abs(dbLon)>180)return false;
        // Display association allows only the sub-2m discrepancy of coordinate rounding.
        double x=Math.toRadians(lon-dbLon)*Math.cos(Math.toRadians((lat+dbLat)/2));
        double y=Math.toRadians(lat-dbLat);
        return 6371008.8*Math.hypot(x,y)<=2.0;
    }
    public static void main(String[] args) {
        if(massgisId("MassGIS BC #4336")!=4336L||massgisId("MassGIS BMP #4379")!=4379L||
           massgisId("massgis #4419 • BC • MILLER'S WOODS AND RIVER BEND")!=4419L||
           massgisId("Known good 93 Walnut Hill Road (#3233)")!=0L||
           massgisId("MassGIS BC #99999999999999999999999")!=0L)throw new AssertionError("exact ID parsing");
        double lat=42.57365,lon=-72.27444;
        if(!sameRecord(4336,4336,lat,lon,lat+0.0000049,lon+0.0000049)||
           sameRecord(4336,4379,lat,lon,lat,lon)||
           sameRecord(4336,4336,lat,lon,lat+0.00003,lon)||
           sameRecord(4336,4336,Double.NaN,lon,lat,lon))throw new AssertionError("wrong record or coordinates could acquire an address label");
        System.out.println("Verifier MassGIS exact-ID display/rounding tests passed; no approval inference");
    }
}
