package main.java.net.osmand.osmandapidemo;

import java.util.*;
import java.util.regex.Pattern;

/** Strict precommit identity checks for an explicitly reviewed new location. */
final class ReviewedSelectionRules {
    private static final Pattern PARK=Pattern.compile("leisure woods|pioneer place|lori (?:circle|cir)|739 daniel shays highway|519 east river street|113 new athol road|ronny court|carol (?:circle|cir)|earl drive|jeri drive|joanne drive|millers river drive|robert drive|106 patricia (?:lane|ln)|miller.?s woods|river bend");
    private static final Pattern UNIT=Pattern.compile("(?:\\b(?:apt|unit|lot)\\s+[a-z0-9-]+|\\b[0-9]+(?:st|nd|rd|th)\\s+floor)");
    private static final Pattern COMPOUND=Pattern.compile("^\\d+\\s*(?:&|-|\\d+/)\\s*\\d+.*");
    static void require(boolean condition,String message) { if(!condition) throw new IllegalArgumentException(message); }
    static boolean validText(String a) {
        if(a==null||a.length()<3||a.length()>500||!a.equals(a.trim()))return false;
        for(int i=0;i<a.length();i++){char c=a.charAt(i); if(Character.isISOControl(c)||c=='¥'||c=='•'||c=='%')return false;}
        return true;
    }
    private static String unit(String k) {
        java.util.regex.Matcher m=UNIT.matcher(k);
        List<String> units=new ArrayList<>();
        while(m.find())units.add(m.group());
        return String.join("|",units);
    }
    static List<String> validate(NativeEditorIdentity n,String primary,List<String> aliases,String raw,boolean corrected){
        require(validText(primary),"Enter a complete primary address");
        require(raw!=null&&!raw.trim().isEmpty(),"Missing original ticket address");
        require(!corrected||!primary.equals(raw),"Correction must change the ticket address");
        LinkedHashSet<String> names=new LinkedHashSet<>();
        names.add(primary);
        for(String alias:aliases){require(validText(alias),"Invalid alias");require(!alias.equals(primary),"Alias duplicates primary");require(names.add(alias),"Duplicate alias");}
        if(corrected)require(!names.contains(raw),"Remove the incorrect ticket text from aliases before saving");
        else names.add(raw);
        require(names.size()<=64,"Too many addresses for one location");
        String park=n.park(primary);
        boolean anyPark=false;
        for(String a:names){require(validText(a),"Invalid address or alias");if(!n.park(a).isEmpty()||PARK.matcher(n.cleanPark(a)).find())anyPark=true;}
        if(anyPark){
            require(!park.isEmpty(),"Missing or unrecognized park/lot number — use the complete ticket identity");
            for(String a:names)require(park.equals(n.park(a)),"Incomplete or different park/lot identity. Correct the ticket instead of saving it as an alias.");
        }else{
            String[] p=n.norm(primary);
            for(String a:names){
                String[] k=n.norm(a);
                require(k[2].isEmpty()&&!COMPOUND.matcher(k[1]).matches(),"Use a complete, recognizable street and town (not a compound address)");
                require(unit(p[0]).equals(unit(k[0])),"Different or incomplete delivery unit; correct the ticket instead");
                // Community mapping is already applied by the shared normalizer.
                String town="";
                for(Object t:n.towns)if(p[0].endsWith(" "+t)){town=(String)t;break;}
                require(!town.isEmpty()&&k[0].endsWith(" "+town),"Different municipality; correct the ticket instead of adding an alias");
            }
        }
        return new ArrayList<>(names);
    }
}
