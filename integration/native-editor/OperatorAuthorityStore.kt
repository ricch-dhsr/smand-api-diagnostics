    /** Authorizations are scoped to one UI operation, bound to the exact action + database snapshot. */
    class AuthorizationRequired(val token:String,val explanation:String):IllegalStateException(explanation)
    private val allowedOverrides=ThreadLocal<Set<String>>()
    private val activeAction=ThreadLocal<String>()
    private val acceptedOverrides=ThreadLocal<MutableList<String>>()
    private val changedDependencies=ThreadLocal<MutableMap<Long,JSONObject>>()
    fun <T> withAuthorization(tokens:Set<String>,body:()->T):T {
        check(allowedOverrides.get()==null){"Nested authorization"}
        allowedOverrides.set(tokens.toSet())
        try{return body()}finally{allowedOverrides.remove()}
    }
    private fun authorize(message:String){
        val action=activeAction.get()?:error("Authorization requires a database write")
        val token=java.security.MessageDigest.getInstance("SHA-256").digest((action+"\n"+message).toByteArray(Charsets.UTF_8)).joinToString(""){(it.toInt() and 255).toString(16).padStart(2,'0')}
        if(token !in (allowedOverrides.get()?:emptySet()))throw AuthorizationRequired(token,message)
        acceptedOverrides.get()?.let{if(message !in it)it.add(message)}
    }
    // Exact rows archived in transactional edit history; the verified pre-edit backup is retained too.
    private val dependencyTables=listOf("delivery_details","manual_resolutions","production_verification_evidence","location_massgis_links")
    private fun dependentRows(db:SQLiteDatabase,id:Long):JSONObject{
        val doc=JSONObject()
        for(t in dependencyTables){
            val arr=JSONArray()
            db.rawQuery("SELECT * FROM "+t+" WHERE location_id=? ORDER BY "+(if(t=="delivery_details")"original_address" else if(t=="location_massgis_links")"massgis_id" else "location_id"),arrayOf(id.toString())).use{c->
                while(c.moveToNext()){
                    val row=JSONObject()
                    for(i in 0 until c.columnCount)row.put(c.getColumnName(i),when(c.getType(i)){
                        0->JSONObject.NULL
                        1->c.getLong(i)
                        2->c.getDouble(i)
                        3->c.getString(i)
                        else->error("Unexpected binary dependent record")
                    })
                    arr.put(row)
                }
            }
            doc.put(t,arr)
        }
        return doc
    }
    private fun recordDependencies(db:SQLiteDatabase,id:Long){
        val before=changedDependencies.get()?:error("Dependent records require a transaction")
        if(!before.containsKey(id))before[id]=dependentRows(db,id)
    }
    private fun describeDependencies(data:JSONObject):String=dependencyTables.joinToString("\n"){t->
        val label=when(t){"production_verification_evidence"->"Verification records";"manual_resolutions"->"Manual resolutions";"delivery_details"->"Delivery details";else->"MassGIS links"}
        "$label: "+data.getJSONArray(t).length()
    }
    private fun dependencyCount(data:JSONObject)=dependencyTables.map{data.getJSONArray(it).length()}.sum()
    private fun clearDependencies(db:SQLiteDatabase,id:Long){
        for(t in dependencyTables)db.execSQL("DELETE FROM "+t+" WHERE location_id=?",arrayOf(id))
    }
    private fun preserveIdFloor(db:SQLiteDatabase){
        if(!live)return
        val max=scalar(db,"SELECT coalesce(max(id),0) FROM locations").toLong()
        val floor=db.rawQuery("SELECT value FROM metadata WHERE key='native_editor.last_id'",null).use{if(it.moveToFirst())it.getString(0).toLong()else 0L}
        db.execSQL("INSERT OR REPLACE INTO metadata(key,value) VALUES('native_editor.last_id',?)",arrayOf(maxOf(max,floor).toString()))
    }
    private fun requireSharedAllocator(db:SQLiteDatabase,removed:Long){
        if(!live||removed<scalar(db,"SELECT max(id) FROM locations").toLong())return
        check(scalar(db,"SELECT count(*) FROM metadata WHERE key='oil_route.id_allocator_v2' AND value='2.2'")=="1"){
            "Install Choose Address Method v2.2 and run it through database verification once before deleting the newest ID. This prevents old Tasker code from reusing that ID."
        }
    }
    private fun restoreDependencies(db:SQLiteDatabase,id:Long,doc:JSONObject){
        for(t in dependencyTables){
            val arr=doc.getJSONArray(t)
            for(i in 0 until arr.length()){
                val r=arr.getJSONObject(i);val cv=android.content.ContentValues()
                val cols=r.keys()
                while(cols.hasNext()){
                    val k=cols.next()
                    when(val value=r.get(k)){
                        JSONObject.NULL->cv.putNull(k)
                        is Int->cv.put(k,value)
                        is Long->cv.put(k,value)
                        is Double->cv.put(k,value)
                        is String->cv.put(k,value)
                        else->error("Unsupported archived value")
                    }
                }
                check(cv.getAsLong("location_id")==id){"Archived location identity differs"}
                db.insertOrThrow(t,null,cv)
            }
        }
    }
