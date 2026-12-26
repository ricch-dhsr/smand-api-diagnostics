package main.java.net.osmand.osmandapidemo

import android.database.sqlite.SQLiteDatabase
import java.io.File
import org.json.JSONObject
import org.json.JSONArray
import java.util.Locale

/** Only opens the marked, private disposable fixture. No external database write path. */
internal class NativeEditorStore(private val dir:File) {
    val file=File(dir,"native_editor_test.sqlite")
    private val backups=File(dir,"native_editor_backups").apply{mkdirs()}
    data class Entry(val id:Long,val address:String,val key:String,val lat:Double,val lon:Double,val by:String,val date:String,val aliases:List<String>)
    data class Suggestion(val address:String,val lat:Double,val lon:Double,val label:String,val id:Long=0,val distance:Float?=null)
    data class ParkInfo(val name:String,val source:String)
    val parkNames=listOf("Leisure Woods","Miller's Woods and River Bend","Pioneer Place")
    private fun parkSite(site:String)=when(site.uppercase(Locale.US)){
        "LEISURE WOODS"->parkNames[0]
        "MILLER'S WOODS AND RIVER BEND"->parkNames[1]
        "PIONEER PLACE CONDOMINIUMS"->parkNames[2]
        else->null
    }
    data class Candidate(val id:String,val evidence:JSONObject,val status:String)
    data class Choice(val label:String,val search:String=label,val action:()->Unit)
    private fun open(f:File=file,write:Boolean=false):SQLiteDatabase {
        val db=SQLiteDatabase.openDatabase(f.path,null,(if(write) SQLiteDatabase.OPEN_READWRITE else SQLiteDatabase.OPEN_READONLY) or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
        try {
            db.rawQuery("SELECT marker FROM native_editor_fixture",null).use { check(it.moveToFirst() && it.getString(0)=="OIL_ROUTE_NATIVE_EDITOR_TEST_V1" && !it.moveToNext()){"Not the marked editor test database"} }
            if(write)db.setForeignKeyConstraintsEnabled(true)
            return db
        }catch(e:Throwable){db.close();throw e}
    }
    private fun verify(db:SQLiteDatabase) {
        db.rawQuery("PRAGMA integrity_check",null).use{check(it.moveToFirst()&&it.getString(0)=="ok"&&!it.moveToNext()){"Integrity check failed"}}
        db.rawQuery("PRAGMA foreign_key_check",null).use{check(!it.moveToFirst()){"Foreign key check failed"}}
    }
    @Synchronized fun install(source:File) {
        open(source).use{verify(it)}
        check(!file.exists()){"Test database already installed; export it before resetting"}
        check(source.renameTo(file)){"Could not install test database"}
    }
    @Synchronized fun export(target:File) { open().use{db->verify(db)};file.copyTo(target,true) }
    private fun rows(db:SQLiteDatabase):List<Entry> {
        val aliases=mutableMapOf<Long,MutableList<String>>()
        db.rawQuery("SELECT location_id,alias FROM aliases ORDER BY alias",null).use{while(it.moveToNext())aliases.getOrPut(it.getLong(0)){mutableListOf()}.add(it.getString(1))}
        return db.rawQuery("SELECT id,address,lookup_key,lat,lon,verified_by,verified_date FROM locations ORDER BY address COLLATE NOCASE,id",null).use{c->
            val all=mutableListOf<Entry>();while(c.moveToNext())all.add(Entry(c.getLong(0),c.getString(1),c.getString(2),c.getDouble(3),c.getDouble(4),c.getString(5)?:"",c.getString(6)?:"",aliases[c.getLong(0)].orEmpty()));all
        }
    }
    @Synchronized fun entries()=open().use{rows(it)}
    @Synchronized fun candidates()=open().use{db-> db.rawQuery("SELECT candidate_id,evidence_json,status FROM native_editor_candidates ORDER BY candidate_id",null).use{c->
        val all=mutableListOf<Candidate>();while(c.moveToNext())all.add(Candidate(c.getString(0),JSONObject(c.getString(1)),c.getString(2)));all
    }}
    private fun hasParkTable(db:SQLiteDatabase)=db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name='native_editor_park_assignments'",null).use{it.moveToFirst()}
    @Synchronized fun parks():Map<Long,ParkInfo> =open().use{db->
        val n=identity(db);val linked=mutableMapOf<Long,MutableSet<String>>()
        db.rawQuery("SELECT l.location_id,m.site FROM location_massgis_links l JOIN massgis m ON m.id=l.massgis_id WHERE m.site<>''",null).use{while(it.moveToNext()){val park=parkSite(it.getString(1));if(park!=null)linked.getOrPut(it.getLong(0)){mutableSetOf()}.add(park)}}
        val out=mutableMapOf<Long,ParkInfo>()
        for(e in rows(db)){
            val matches=mutableSetOf<String>();matches.addAll(linked[e.id].orEmpty())
            for(a in (e.aliases+e.address).distinct()){
                val known=n.park(a).substringBefore(':')
                when(known){"leisure"->matches.add(parkNames[0]);"daniel"->matches.add(parkNames[1]);"pioneer"->matches.add(parkNames[2])}
                // Classification only. These street associations do not create lot equivalence or aliases.
                val clean=n.cleanPark(a)
                if(Regex("^[0-9]+[a-z]? (?:lori circle|lori cir|jeri drive) (?:athol|orange)$").matches(clean))matches.add(parkNames[1])
                if(Regex("^113 new athol road(?: (?:lot|unit|apt|apartment|#) ?[0-9]+[a-z]?)? orange$").matches(clean) ||
                    Regex("^[0-9]+[a-z]? pioneer place orange$").matches(clean))matches.add(parkNames[2])
            }
            if(matches.size==1)out[e.id]=ParkInfo(matches.first(),"Address / linked MassGIS")
            if(matches.size>1)out[e.id]=ParkInfo("Conflicting park classifications","Needs manual review")
        }
        if(hasParkTable(db))db.rawQuery("SELECT location_id,park_name FROM native_editor_park_assignments",null).use{while(it.moveToNext()){val name=it.getString(1);if(name.isBlank())out[it.getLong(0)]=ParkInfo("","Explicitly not a park")else out[it.getLong(0)]=ParkInfo(name,"Manually assigned")}}
        out
    }
    @Synchronized fun assignPark(e:Entry,name:String?)=write("park classification #${e.id}: "+(name?:"automatic")){db->
        current(db,e);require(name==null||name.isBlank()||name in parkNames)
        db.execSQL("CREATE TABLE IF NOT EXISTS native_editor_park_assignments(location_id INTEGER PRIMARY KEY REFERENCES locations(id) ON DELETE CASCADE,park_name TEXT NOT NULL)")
        if(name==null)db.execSQL("DELETE FROM native_editor_park_assignments WHERE location_id=?",arrayOf(e.id))
        else db.execSQL("INSERT OR REPLACE INTO native_editor_park_assignments(location_id,park_name) VALUES(?,?)",arrayOf(e.id,name))
        e.id
    }
    private fun identity(db:SQLiteDatabase):NativeEditorIdentity {
        val map=mutableMapOf<String,MutableList<String>>();val towns=mutableSetOf<String>()
        db.rawQuery("SELECT community,municipality FROM community_mapping",null).use{while(it.moveToNext()){val a=it.getString(0);val b=it.getString(1);map.getOrPut(a){mutableListOf()}.add(b);towns.add(a);towns.add(b)}}
        db.rawQuery("SELECT DISTINCT lower(town) FROM massgis",null).use{while(it.moveToNext())towns.add(it.getString(0))}
        return NativeEditorIdentity(map,towns.sortedByDescending{it.length})
    }
    private fun key(n:NativeEditorIdentity,a:String):String {
        val park=n.park(a);return if(park.isNotBlank())"park:"+park else n.norm(a)[0]
    }
    private fun checkAddress(n:NativeEditorIdentity,a:String) {
        require(a.length in 3..500 && a.none{it.isISOControl()||it=='¥'||it=='•'}){"Invalid address"}
        require(n.park(a).isNotEmpty() || n.norm(a)[2].isEmpty()){"Use a complete, recognizable town and street address"}
    }
    private fun unique(db:SQLiteDatabase,n:NativeEditorIdentity,address:String,except:Long) {
        checkAddress(n,address);val k=key(n,address)
        val conflict=rows(db).firstOrNull{it.id!=except && (key(n,it.address)==k || it.aliases.any{a->key(n,a)==k})}
        check(conflict==null){"Address belongs to #${conflict?.id}: ${conflict?.address}. Select that location instead."}
        db.rawQuery("SELECT location_id,original_address FROM delivery_details WHERE location_id<>?",arrayOf(except.toString())).use{while(it.moveToNext())check(key(n,it.getString(1))!=k){"Historical address belongs to #${it.getLong(0)}. Review before changing."}}
    }
    private fun now()=java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US).format(java.util.Date())
    private fun snapshot(db:SQLiteDatabase):File {
        val f=File(backups,"backup_"+java.util.UUID.randomUUID()+".sqlite")
        // Android SQLite default rollback journal; native snapshot includes committed pages.
        db.execSQL("VACUUM INTO ?",arrayOf(f.path))
        open(f).use{verify(it)}
        return f
    }
    private fun write(action:String,body:(SQLiteDatabase)->Long):Long {
        return open(write=true).use{db->
            val backup=snapshot(db)
            db.beginTransaction()
            try {
                val id=body(db)
                val rec=JSONObject().put("mode","native_editor_test").put("action",action).put("location_id",id).put("date",now()).put("backup",backup.name)
                db.execSQL("INSERT INTO office_location_history(record) VALUES(?)",arrayOf(rec.toString()))
                verify(db);db.setTransactionSuccessful();id
            } finally {db.endTransaction()}
        }
    }
    private fun coords(lat:Double,lon:Double){require(lat.isFinite()&&lon.isFinite()&&lat in 41.0..44.0&&lon in -74.0..-69.0){"Invalid regional coordinates"}}
    private fun current(db:SQLiteDatabase,e:Entry){check(rows(db).firstOrNull{it.id==e.id}==e){"Location changed; reload before saving"}}
    private fun candidate(db:SQLiteDatabase,c:String?,id:Long){if(c!=null){val st=db.compileStatement("UPDATE native_editor_candidates SET status='resolved',location_id=? WHERE candidate_id=? AND status='pending'");st.bindLong(1,id);st.bindString(2,c);check(st.executeUpdateDelete()==1){"Candidate already changed"}}}
    @Synchronized fun add(address:String,lat:Double,lon:Double,candidateId:String?=null):Long=write("add "+address){db->
        coords(lat,lon);val n=identity(db);unique(db,n,address,0)
        // Store the real production lookup key, not the UI conflict key.
        val k=n.norm(address)[0]
        val st=db.compileStatement("INSERT INTO locations(address,lookup_key,lat,lon,verified_by,verified_date) VALUES(?,?,?,?,?,?)")
        st.bindString(1,address);st.bindString(2,k);st.bindDouble(3,lat);st.bindDouble(4,lon);st.bindString(5,"native_editor_test");st.bindString(6,now())
        val id=st.executeInsert();check(id>0)
        db.execSQL("INSERT INTO aliases(alias,location_id) VALUES(?,?)",arrayOf(address,id))
        val ev=JSONObject().put("mode","native_editor_test").put("address",address).put("lat",lat).put("lon",lon).put("candidate_id",candidateId)
        db.execSQL("INSERT INTO production_verification_evidence VALUES(?,?)",arrayOf(id,ev.toString()))
        if(candidateId!=null)db.rawQuery("SELECT evidence_json FROM native_editor_candidates WHERE candidate_id=?",arrayOf(candidateId)).use{if(it.moveToFirst()){val raw=JSONObject(it.getString(0)).optString("raw_address");if(raw.isNotBlank()&&raw!=address){unique(db,n,raw,id);db.execSQL("INSERT OR IGNORE INTO aliases VALUES(?,?)",arrayOf(raw,id))}}}
        candidate(db,candidateId,id);id
    }
    @Synchronized fun relocate(e:Entry,lat:Double,lon:Double)=write("move #${e.id} from ${e.lat},${e.lon} to $lat,$lon"){db->
        current(db,e);coords(lat,lon);db.execSQL("UPDATE locations SET lat=?,lon=?,verified_by=?,verified_date=? WHERE id=?",arrayOf(lat,lon,"native_editor_test",now(),e.id));e.id
    }
    @Synchronized fun alias(e:Entry,a:String,old:String?=null,candidateId:String?=null)=write("alias #${e.id}: $a"){db->
        current(db,e);val n=identity(db);unique(db,n,a,e.id)
        if(old!=null){check(old!=e.address && old in e.aliases){"Cannot edit the primary as an alias"};db.execSQL("DELETE FROM aliases WHERE alias=? AND location_id=?",arrayOf(old,e.id))}
        db.execSQL("INSERT OR IGNORE INTO aliases VALUES(?,?)",arrayOf(a,e.id));candidate(db,candidateId,e.id);e.id
    }
    @Synchronized fun removeAlias(e:Entry,a:String)=write("remove alias #${e.id}: $a"){db->
        current(db,e);require(a!=e.address && a in e.aliases);db.execSQL("DELETE FROM aliases WHERE alias=? AND location_id=?",arrayOf(a,e.id));e.id
    }
    @Synchronized fun promoteAlias(e:Entry,a:String):Long {
        require(a!=e.address && a in e.aliases){"Select an existing alias"}
        return rename(e,a)
    }
    @Synchronized fun rename(e:Entry,a:String)=write("rename #${e.id}: ${e.address} to $a"){db->
        current(db,e);val n=identity(db);unique(db,n,a,e.id)
        db.execSQL("INSERT OR IGNORE INTO aliases VALUES(?,?)",arrayOf(e.address,e.id));db.execSQL("INSERT OR IGNORE INTO aliases VALUES(?,?)",arrayOf(a,e.id))
        db.execSQL("UPDATE locations SET address=?,lookup_key=? WHERE id=?",arrayOf(a,n.norm(a)[0],e.id));e.id
    }
    @Synchronized fun split(e:Entry,a:String,lat:Double,lon:Double)=write("split alias #${e.id}: $a"){db->
        current(db,e);require(a!=e.address && a in e.aliases);coords(lat,lon);val n=identity(db);unique(db,n,a,e.id)
        val k=n.norm(a)[0];check(k!=e.key){"Alias is the same normalized identity; cannot split"}
        db.execSQL("INSERT INTO locations(address,lookup_key,lat,lon,verified_by,verified_date) VALUES(?,?,?,?,?,?)",arrayOf(a,k,lat,lon,"native_editor_test",now()))
        val id=db.rawQuery("SELECT last_insert_rowid()",null).use{it.moveToFirst();it.getLong(0)}
        db.execSQL("DELETE FROM aliases WHERE alias=? AND location_id=?",arrayOf(a,e.id))
        db.execSQL("INSERT INTO aliases VALUES(?,?)",arrayOf(a,id))
        db.execSQL("UPDATE delivery_details SET location_id=? WHERE original_address=? AND location_id=?",arrayOf(id,a,e.id));id
    }
    @Synchronized fun merge(keep:Entry,drop:Entry)=write("merge #${drop.id} into #${keep.id}"){db->
        current(db,keep);current(db,drop);require(keep.id!=drop.id)
        // Preserve dependent evidence; do not merge independently evidenced locations blindly.
        for(t in listOf("production_verification_evidence","manual_resolutions","location_massgis_links","delivery_details","native_editor_candidates")){
            db.rawQuery("SELECT count(*) FROM $t WHERE location_id=?",arrayOf(drop.id.toString())).use{it.moveToFirst();check(it.getInt(0)==0){"Merge held: #${drop.id} has $t evidence; no data discarded"}}
        }
        if(hasParkTable(db))db.rawQuery("SELECT 1 FROM native_editor_park_assignments WHERE location_id=?",arrayOf(drop.id.toString())).use{check(!it.moveToFirst()){"Merge held: source has a manual park classification. Review it first."}}
        (drop.aliases+drop.address).distinct().forEach{db.execSQL("INSERT OR IGNORE INTO aliases VALUES(?,?)",arrayOf(it,keep.id))}
        db.execSQL("DELETE FROM aliases WHERE location_id=?",arrayOf(drop.id));db.execSQL("DELETE FROM locations WHERE id=?",arrayOf(drop.id));keep.id
    }
    @Synchronized fun history():List<String> =open().use{db->db.rawQuery("SELECT record FROM office_location_history ORDER BY id DESC LIMIT 300",null).use{c->val r=mutableListOf<String>();while(c.moveToNext())r.add(c.getString(0));r}}
    @Synchronized fun undo(){
        val record=history().firstOrNull()?.let{JSONObject(it)}?:error("No edit")
        check(record.optString("mode")=="native_editor_test"&&record.has("backup")&&record.optString("action")!="undo"){"No latest editor edit available to undo"}
        val old=File(backups,record.getString("backup"));check(old.canonicalFile.parentFile==backups.canonicalFile){ "Invalid backup" }
        open(old).use{verify(it)}
        open(write=true).use{snapshot(it)}
        val tmp=File(dir,"native_editor_restore.sqlite");old.copyTo(tmp,true)
        open(tmp,true).use{db->db.execSQL("INSERT INTO office_location_history(record) VALUES(?)",arrayOf(JSONObject().put("mode","native_editor_test").put("action","undo").put("date",now()).put("undone",record).toString()));verify(db)}
        check(listOf("-journal","-wal","-shm").none{File(file.path+it).exists()}){"Close database before restoring"}
        check(tmp.renameTo(file)){"Restore failed"}
    }
    private fun readSuggestions(c:android.database.Cursor):List<Suggestion>{
        val out=mutableListOf<Suggestion>()
        while(c.moveToNext()){
            val unit=c.getString(3).orEmpty();val site=c.getString(4).orEmpty()
            val a=c.getString(1)+" "+c.getString(2)+(if(unit.isNotBlank())(if(site=="LEISURE WOODS"||site.contains("RIVER BEND"))" Lot " else " Unit ")+unit else "")+", "+c.getString(5)+", MA "+c.getString(6).orEmpty()
            val lat=c.getDouble(7);val lon=c.getDouble(8)
            if(lat in 41.0..44.0&&lon in -74.0..-69.0)out.add(Suggestion(a,lat,lon,"MassGIS #${c.getLong(0)} • ${c.getString(9)}"+if(site.isNotBlank())" • $site" else "",c.getLong(0)))
        }
        return out
    }
    private val columns="m.id,m.number,m.street,m.unit,m.site,m.town,m.zip,m.lat,m.lon,m.point_type"
    // Display existing recorded provider links as evidence, even when outside the local radius.
    @Synchronized fun linkedMassgis(id:Long):List<Suggestion> =open().use{db->
        db.rawQuery("SELECT $columns FROM massgis m JOIN location_massgis_links l ON l.massgis_id=m.id WHERE l.location_id=? ORDER BY m.id LIMIT 60",arrayOf(id.toString())).use{readSuggestions(it)}
    }
    @Synchronized fun nearbyMassgis(lat:Double,lon:Double,radius:Double=120.0,limit:Int=60):List<Suggestion> =open().use{db->
        coords(lat,lon)
        val dy=radius/110000.0;val dx=radius/(110000.0*kotlin.math.cos(Math.toRadians(lat)))
        val points=db.rawQuery("SELECT $columns FROM massgis m WHERE m.lat BETWEEN ? AND ? AND m.lon BETWEEN ? AND ?",arrayOf((lat-dy).toString(),(lat+dy).toString(),(lon-dx).toString(),(lon+dx).toString())).use{readSuggestions(it)}
        points.map{p->val d=FloatArray(1);android.location.Location.distanceBetween(lat,lon,p.lat,p.lon,d);p.copy(distance=d[0])}.filter{it.distance!!<=radius}.sortedBy{it.distance}.take(limit)
    }
    @Synchronized fun parkSuggestions(name:String):List<Suggestion> =open().use{db->
        val site=when(name){parkNames[0]->"LEISURE WOODS";parkNames[1]->"MILLER'S WOODS AND RIVER BEND";parkNames[2]->"PIONEER PLACE CONDOMINIUMS";else->error("Unknown park")}
        db.rawQuery("SELECT $columns FROM massgis m WHERE m.site=? ORDER BY CAST(m.unit AS INTEGER),m.unit,m.id",arrayOf(site)).use{readSuggestions(it)}
    }
    @Synchronized fun suggestions(query:String):List<Suggestion> =open().use{db->
        val tokens=query.lowercase(Locale.US).split(Regex("[^a-z0-9]+")).filter{it.isNotBlank()}.take(8)
        if(tokens.isEmpty())return@use emptyList()
        val where=tokens.joinToString(" AND "){"lower(m.number||' '||m.street||' '||coalesce(m.unit,'')||' '||coalesce(m.site,'')||' '||m.town||' '||coalesce(m.community,'')||' '||coalesce(m.zip,'')) LIKE ?"}
        val args=tokens.map{"%$it%"}.toTypedArray()
        db.rawQuery("SELECT $columns FROM massgis m WHERE $where ORDER BY CASE WHEN m.number=? THEN 0 ELSE 1 END,m.street,m.number LIMIT 100",args+tokens.first()).use{readSuggestions(it)}
    }
}
