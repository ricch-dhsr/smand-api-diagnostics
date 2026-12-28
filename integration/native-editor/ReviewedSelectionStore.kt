    private fun validateReviewedSelection(db:SQLiteDatabase,primary:String,aliases:List<String>,raw:String,corrected:Boolean,lat:Double,lon:Double):List<String>{
        check(live){"Production database required"}
        coords(lat,lon);require(lat<=43.0){"Outside route verification bounds"}
        val n=identity(db)
        val names=ReviewedSelectionRules.validate(n,primary,aliases,raw,corrected)
        val entries=rows(db)
        for(a in names){
            unique(db,n,a,0)
            val k=n.norm(a)[0]
            check(scalar(db,"SELECT count(*) FROM locations WHERE lookup_key=?",arrayOf(k))=="0"){"Existing location lookup key; select the known-good location instead"}
            // The Tasker lookup checks normalized text before its park-specific fallback.
            check(entries.none{e->(listOf(e.address)+e.aliases).any{n.norm(it)[0]==k}}){"Existing normalized address; select that known-good location instead"}
        }
        val park=n.park(primary)
        if(park.isNotBlank()){
            db.rawQuery("SELECT pattern,replacement FROM recognition_rules WHERE status='manual_candidate' AND lat IS NOT NULL AND lon IS NOT NULL",null).use{c->
                while(c.moveToNext()){
                    var p=n.park(c.getString(0).replace('*',' ').replace(',',' '))
                    if(p.isBlank())p=n.park(c.getString(1))
                    check(p!=park){"Existing manual park rule requires the established database editor review"}
                }
            }
        }
        return names
    }
    @Synchronized fun reviewSelectionCheck(primary:String,aliases:List<String>,raw:String,corrected:Boolean,lat:Double,lon:Double):List<String> =
        open().use{db->validateReviewedSelection(db,primary,aliases,raw,corrected,lat,lon)}
    @Synchronized fun addReviewedSelection(primary:String,aliases:List<String>,raw:String,corrected:Boolean,lat:Double,lon:Double,requestId:String,source:String):Long =
        write("add reviewed selection "+primary){db->
            val names=validateReviewedSelection(db,primary,aliases,raw,corrected,lat,lon)
            val n=identity(db);val id=nextId(db);check(id in 1L..Int.MAX_VALUE.toLong()){"Location ID outside route lookup range"}
            db.execSQL("INSERT INTO locations(id,address,lookup_key,lat,lon,verified_by,verified_date) VALUES(?,?,?,?,?,?,?)",arrayOf(id,primary,n.norm(primary)[0],lat,lon,mode,now()))
            for(a in names)db.execSQL("INSERT INTO aliases(alias,location_id) VALUES(?,?)",arrayOf(a,id))
            val routeAddress=if(corrected)primary else raw
            db.execSQL("INSERT INTO delivery_details(location_id,original_address,detail) VALUES(?,?,?)",arrayOf(id,routeAddress,""))
            val ev=JSONObject().put("mode",mode).put("method","explicit_reviewed_selection").put("address",primary)
                .put("original_ticket_address",raw).put("route_address",routeAddress).put("ticket_corrected",corrected)
                .put("aliases",JSONArray(names)).put("lat",lat).put("lon",lon).put("request_id",requestId).put("source_label",source)
            db.execSQL("INSERT INTO production_verification_evidence VALUES(?,?)",arrayOf(id,ev.toString()))
            id
        }
