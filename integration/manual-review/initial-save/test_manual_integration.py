#!/usr/bin/env python3
"""Exercise the actual generated Java transaction and identity guards with host stubs.
Not an Android/BeanShell emulator; separate SQLite tests check actual schema constraints.
"""
from pathlib import Path
import tempfile, subprocess, sqlite3, re, sys
source = (Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).with_name("Initial_Save_Manual_Integration_v1.0-pre4.java.txt")).read_text()
norm = source[source.index("String apos("):source.index("void addKey(")]
park = source[source.index("String cleanPark("):source.index("void addSet(")]
methods = source[source.index("void requireFixture("):source.index("/* Marker labels")]
methods += source[source.index("void requireManualIdentity("):source.index("void recordNew(")]
methods = methods.replace("android.content.ContentValues", "ContentValues")
prefix = r'''
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;
class ManualTest {
    Map mapping=new HashMap(); List towns=new ArrayList();
    Map<String,String> vars=new HashMap<>();
    String reviewVar(String k){return vars.getOrDefault(k,"");}
    static class JSONObject {
        Map<String,Object> m=new HashMap<>();
        JSONObject put(String k,Object v){m.put(k,v);return this;}
        String optString(String k){Object v=m.get(k);return v==null?"":v.toString();}
        double optDouble(String k,double def){Object v=m.get(k);return v instanceof Number?((Number)v).doubleValue():def;}
        public String toString(){return m.toString();}
    }
    static class JSONArray {
        List<Double> v=new ArrayList<>();
        JSONArray put(double x){v.add(x);return this;}
        int length(){return v.size();}
        double getDouble(int i){return v.get(i);}
        double optDouble(int i,double d){return i<v.size()?v.get(i):d;}
    }
    static class ContentValues {
        Map<String,Object> data=new HashMap<>();
        void put(String k,Object v){data.put(k,v);}
    }
    static class Cursor {
        List<String> rows;int i=-1;
        Cursor(List<String> rows){this.rows=rows;}
        boolean moveToFirst(){i=0;return i<rows.size();}
        boolean moveToNext(){return ++i<rows.size();}
        int getInt(int k){return Integer.parseInt(rows.get(i));}
        String getString(int k){return rows.get(i);}
        void close(){}
    }
    static class SQLiteDatabase {
        boolean fixture=true,failEvidence=false,existing=false,tx=false,success=false;
        final List<String> identities=new ArrayList<>();
        ContentValues pending,last; int committed=0,details=0,evidence=0,stagedDetails,stagedEvidence;
        Cursor rawQuery(String sql,String[] args){
            if(sql.contains("manual_integration_fixture"))return new Cursor(fixture?List.of("1"):List.of());
            if(sql.contains("UNION ALL"))return new Cursor(identities);
            if(sql.contains("lookup_key"))return new Cursor(existing?List.of("8"):List.of());
            throw new IllegalArgumentException(sql);
        }
        void beginTransaction(){if(tx)throw new AssertionError("nested transaction");tx=true;success=false;pending=null;stagedDetails=0;stagedEvidence=0;}
        long insertOrThrow(String table,String col,ContentValues v){if(!tx)throw new AssertionError();pending=v;return 42L;}
        void execSQL(String sql){if(!tx)throw new AssertionError();}
        void execSQL(String sql,Object[] args){
            if(!tx||pending==null)throw new AssertionError();
            if(sql.contains("delivery_details"))stagedDetails++;
            else if(sql.contains("production_verification_evidence")){if(failEvidence)throw new RuntimeException("injected evidence failure");stagedEvidence++;}
            else throw new AssertionError(sql);
        }
        void setTransactionSuccessful(){success=true;}
        void endTransaction(){if(success){committed++;details+=stagedDetails;evidence+=stagedEvidence;last=pending;}tx=false;pending=null;}
    }
'''
suffix = r'''
    void assertTrue(boolean v,String why){if(!v)throw new AssertionError(why);}
    interface Check {void run() throws Exception;}
    void reject(Check c,String why)throws Exception {try{c.run();}catch(Exception ex){return;}throw new AssertionError("not rejected: "+why);}
    JSONObject approval(String a){return new JSONObject().put("request_id","test-request").put("address",a).put("route_name","Test route").put("ticket_filename","001_ticket.jpg").put("ticket_match","unique_filename_address").put("status","approved").put("approval_mode","manual").put("source_label","Manual map").put("lat",42.5).put("lon",-72.33);}
    void run() throws Exception {
        towns.add("athol");towns.add("orange");towns.add("new salem");
        vars.put("manual_review_request_id","test-request");vars.put("manual_review_status","approved");
        String a="100 Example Road, Athol, MA 01331";
        JSONObject result=new JSONObject().put("status","review"), evidence=new JSONObject();
        SQLiteDatabase db=new SQLiteDatabase();
        assertTrue(saveManualNew(db,a,result,evidence,approval(a),"Test route")==42,"new insertion");
        assertTrue(db.committed==1&&db.details==1&&db.evidence==1&&a.equals(db.last.data.get("address"))&&"Manual".equals(db.last.data.get("verified_by")),"all rows committed exactly once and original preserved");
        db.identities.add("100 Example Rd, Athol, MA");
        reject(()->saveManualNew(db,a,result,evidence,approval(a),"Test route"),"normalized existing address/alias/detail");
        db.identities.clear();db.existing=true;
        reject(()->saveManualNew(db,a,result,evidence,approval(a),"Test route"),"existing lookup key");
        db.existing=false;
        reject(()->saveManualNew(db,a,result,evidence,approval(a).put("status","cancelled"),"Test route"),"cancel");
        reject(()->saveManualNew(db,a,result,evidence,approval(a).put("request_id","old-id"),"Test route"),"stale request");
        reject(()->saveManualNew(db,a,result,evidence,approval(a).put("address","other"),"Test route"),"wrong address");
        reject(()->saveManualNew(db,a,result,evidence,approval(a).put("route_name","wrong"),"Test route"),"wrong route");
        reject(()->saveManualNew(db,a,result,evidence,approval(a).put("ticket_match","guess"),"Test route"),"unverified ticket");
        reject(()->saveManualNew(db,a,result,evidence,approval(a).put("lat",Double.NaN),"Test route"),"NaN");
        reject(()->saveManualNew(db,a,result,evidence,approval(a).put("lat",44.0),"Test route"),"database bounds");
        reject(()->requireManualIdentity("519 East River Street Lot 102, Orange, MA",result),"park identity");
        reject(()->requireManualIdentity("100 Example Road Apt 1, Athol, MA",result),"delivery unit");
        reject(()->requireManualIdentity("100 Example Road",result),"missing locality");
        reject(()->requireManualIdentity(a,new JSONObject().put("status","known_good")),"established location");
        db.fixture=false;reject(()->saveManualNew(db,a,result,evidence,approval(a),"Test route"),"fixture marker");db.fixture=true;
        db.failEvidence=true;reject(()->saveManualNew(db,a,result,evidence,approval(a),"Test route"),"transaction rollback after detail insert");
        assertTrue(db.committed==1&&db.details==1&&db.evidence==1&&!db.tx,"no rejected request committed and transaction closed");
        assertTrue(legacyRow(a,null,false).equals(a+"¥¥false"),"unresolved no coordinates");
        assertTrue(legacyRow(a,new JSONArray().put(42.5).put(-72.33),true).equals(a+"¥42.5,-72.33¥true"),"legacy result");
        System.out.println("PASS manual transaction guards, approval correlation, new insert, rollback and legacy output");
    }
    public static void main(String[] args)throws Exception {new ManualTest().run();}
}
'''
with tempfile.TemporaryDirectory() as td:
    path=Path(td)/"ManualTest.java";path.write_text(prefix+norm+park+methods+suffix)
    subprocess.run(["java",str(path)],check=True)
# Run the SQL in the actual Java action against a disposable minimal SQLite schema.
db=sqlite3.connect(":memory:");db.execute("pragma foreign_keys=on")
db.executescript("""
CREATE TABLE locations(id INTEGER PRIMARY KEY,address TEXT,lookup_key TEXT UNIQUE,lat REAL,lon REAL,verified_by TEXT,verified_date TEXT);
CREATE TABLE aliases(alias TEXT,location_id INTEGER REFERENCES locations(id),PRIMARY KEY(alias,location_id));
CREATE TABLE delivery_details(location_id INTEGER REFERENCES locations(id),original_address TEXT,detail TEXT,account_id TEXT,PRIMARY KEY(location_id,original_address));
CREATE TABLE manual_integration_fixture(purpose TEXT PRIMARY KEY,fixture_version INTEGER NOT NULL);
""")
body=source[source.index("long saveManualNew("):source.index("void recordNew(")]
sqls=re.findall(r'db\.execSQL\("([^"]+)"',body)
assert len(sqls)==3,sqls
db.execute(sqls[0]);db.commit()
def insert(fail=False):
    with db:
        c=db.execute("INSERT INTO locations(address,lookup_key,lat,lon,verified_by,verified_date) VALUES (?,?,?,?,?,?)",("100 Example Road","100 example road",42.5,-72.33,"Manual","test"))
        id=c.lastrowid;db.execute(sqls[1],(id,"100 Example Road",""))
        if fail: raise RuntimeError("simulate failure after first two inserts")
        db.execute(sqls[2],(id,"{}"))
try:insert(True)
except RuntimeError:pass
assert db.execute("SELECT count(*) FROM locations").fetchone()==(0,)
assert db.execute("SELECT count(*) FROM delivery_details").fetchone()==(0,)
insert()
assert db.execute("SELECT count(*) FROM production_verification_evidence").fetchone()==(1,)
assert not db.execute("PRAGMA foreign_key_check").fetchall()
print("PASS SQLite constraints and atomic rollback of actual insert SQL")
