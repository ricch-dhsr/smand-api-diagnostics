#!/usr/bin/env python3
"""Compile the exact Tasker writer with simple cursor stubs; verify roundtrip with APK parser."""
from pathlib import Path
import tempfile, subprocess
here=Path(__file__).parent
source=(here.parent/"initial-save/Initial_Save_Manual_Integration_v1.0-pre5.java.txt").read_text()
writer=source[source.index("String snapshotText("):source.index("String runManualReview(SQLiteDatabase db)")]
parser=(here/"KnownGoodReferenceSnapshot.java").read_text().replace("package main.java.net.osmand.osmandapidemo;","")
prefix=r'''
import java.util.*;
import java.io.*;
import java.net.URLDecoder;
class TaskerSnapshotTest {
    static class Cursor {
        List<Object[]> rows;
        int i=-1;
        Cursor(List<Object[]> rows){this.rows=rows;}
        boolean moveToNext(){return ++i<rows.size();}
        Object at(int col){return rows.get(i)[col];}
        long getLong(int col){return ((Number)at(col)).longValue();}
        double getDouble(int col){return ((Number)at(col)).doubleValue();}
        boolean isNull(int col){return at(col)==null;}
        String getString(int col){return (String)at(col);}
        void close(){}
    }
    static class SQLiteDatabase {
        List<Object[]> rows=new ArrayList<>();
        Cursor rawQuery(String q,String[] p){
            if(!q.startsWith("SELECT l.id,l.address,l.lat,l.lon,l.verified_by,l.verified_date,a.alias FROM locations l LEFT JOIN aliases a ON a.location_id=l.id ORDER BY l.id,a.alias"))throw new AssertionError(q);
            return new Cursor(rows);
        }
    }
'''
suffix=r'''
    void run() throws Exception {
        SQLiteDatabase db=new SQLiteDatabase();
        db.rows.add(new Object[]{1L,"123 & Main Street, Athol",42.5,-72.3,"Manual","2026-12-25","A|B + 1"});
        db.rows.add(new Object[]{1L,"123 & Main Street, Athol",42.5,-72.3,"Manual","2026-12-25","Alias two"});
        db.rows.add(new Object[]{7L,"45 Elm Street",42.6,-72.2,null,null,null});
        for(int i=8;i<2246;i++)db.rows.add(new Object[]{(long)i,"Location "+i,42.5+i*0.00001,-72.3,"OriginalKnownGood","",null});
        File f=File.createTempFile("known_good_test_",".tsv");
        String req="00000000-0000-0000-0000-000000000001";
        try {
            int count=writeKnownGoodSnapshot(db,f,req);
            if(count!=2240)throw new AssertionError(count);
            List<KnownGoodReferenceSnapshot.Point> parsed;
            try(FileReader r=new FileReader(f)){parsed=KnownGoodReferenceSnapshot.read(r,req,count);}
            if(parsed.size()!=2240||!parsed.get(0).aliases.equals(List.of("A|B + 1","Alias two"))||!parsed.get(0).address.equals("123 & Main Street, Athol")||!parsed.get(0).verifiedBy.equals("Manual")||!parsed.get(0).verifiedDate.equals("2026-12-25")||!parsed.get(1).aliases.isEmpty())throw new AssertionError("metadata");
            db.rows.add(new Object[]{2246L,"Invalid",null,-72.3,"","",null});
            boolean failed=false;try{writeKnownGoodSnapshot(db,f,req);}catch(Exception ex){failed=true;}
            if(!failed)throw new AssertionError("bad coordinate accepted");
        }finally{f.delete();}
        System.out.println("PASS: Tasker writer -> APK parser, 2240 locations and aliases, invalid rows rejected");
    }
    public static void main(String[] args)throws Exception{new TaskerSnapshotTest().run();}
}
'''
with tempfile.TemporaryDirectory() as tmp:
    p=Path(tmp)
    parser=parser[parser.index("public final class KnownGoodReferenceSnapshot"):].replace("public final class KnownGoodReferenceSnapshot","final class KnownGoodReferenceSnapshot",1)
    (p/"TaskerSnapshotTest.java").write_text(prefix+writer+suffix+parser)
    subprocess.run(["java","TaskerSnapshotTest.java"],cwd=p,check=True)
assert 'runManualReview(db)' in source
assert 'returnedCount!=knownGoodCount' in source
assert 'revokeUriPermission(manager,knownGoodUri' in source
assert 'knownGoodFile.delete()' in source
