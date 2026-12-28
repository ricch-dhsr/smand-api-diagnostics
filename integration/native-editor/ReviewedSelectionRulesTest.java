package main.java.net.osmand.osmandapidemo;
import java.util.*;
final class ReviewedSelectionRulesTest {
    static NativeEditorIdentity n = new NativeEditorIdentity(new HashMap<>(),Arrays.asList("new salem","athol","orange"));
    static void yes(String primary,List<String> aliases,String raw,boolean corrected,int size) {
        List<String> names=ReviewedSelectionRules.validate(n,primary,aliases,raw,corrected);
        if(names.size()!=size||!names.get(0).equals(primary))throw new AssertionError(names);
        if(corrected&&names.contains(raw))throw new AssertionError("Incorrect raw text retained");
    }
    static void no(String primary,List<String> aliases,String raw,boolean corrected) {
        try{ReviewedSelectionRules.validate(n,primary,aliases,raw,corrected);throw new AssertionError("Accepted invalid identity: "+raw);}catch(IllegalArgumentException expected){}
    }
    public static void main(String[] args){
        String raw="739 Daniel Shays Highway, Athol, MA 01331";
        String lot="739 Daniel Shays Highway Lot 153, Athol, MA";
        String alias="153 Robert Drive, Athol, MA";
        yes(lot,Arrays.asList(alias),raw,true,2); // Synthetic lot, NOT the user's actual ticket.
        no(lot,Arrays.asList(alias),raw,false);
        no(lot,Arrays.asList(raw),raw,true);
        no(raw,Collections.emptyList(),raw,false);
        no(lot,Arrays.asList("739 Daniel Shays Hwy Lot 154, Athol, MA"),raw,true);
        no("155 Lori Circle, Athol, MA",Collections.emptyList(),raw,true);
        yes("739 Daniel Shays Highway Lot 156, Athol, MA",Arrays.asList("156 Lori Circle, Athol, MA"),raw,true,2);
        yes("102 Leisure Woods, Orange, MA",Arrays.asList("519 East River Street Lot 102, Orange, MA"),"102 Leisure Woods, Orange, MA",false,2);
        yes("12 Garnett Hill Road, New Salem, MA",Arrays.asList("12 Garnet Hill Rd, New Salem, MA"),"12 Garnett Hill Road, New Salem, MA",false,2);
        yes("12 Garnett Hill Road, New Salem, MA",Collections.emptyList(),"12 Garnet Hill Rd, New Salem, MA",false,2);
        no("12 Garnett Hill Road, New Salem, MA",Arrays.asList("12 Garnet Hill Rd, Orange, MA"),"12 Garnett Hill Road, New Salem, MA",false);
        no("12 Main Street Apt 1, Athol, MA",Arrays.asList("12 Main Street Apt 2, Athol, MA"),"12 Main Street Apt 1, Athol, MA",false);
        no("12 Main Street, Athol, MA",Arrays.asList("12 Main Street Apt 1, Athol, MA"),"12 Main Street, Athol, MA",false);
        no("12-14 Main Street, Athol, MA",Collections.emptyList(),"12-14 Main Street, Athol, MA",false);
        no("12 % Main Street, Athol, MA",Collections.emptyList(),"12 % Main Street, Athol, MA",false);
        no("12 Main Street",Collections.emptyList(),"12 Main Street",false);
        System.out.println("Reviewed selection: 15 identity fixtures passed; correction, alias, park/lot, town and unit protection");
    }
}
