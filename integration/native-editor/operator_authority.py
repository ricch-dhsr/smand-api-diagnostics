from pathlib import Path
import sys,re
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path('source')
p=next(root.rglob('NativeEditorStore.kt'))
m=next(root.rglob('MainActivity.kt'))
g=p.parents[6]/'build.gradle' if len(p.parents)>6 else None
if g is not None and not g.exists():g=None
here=Path(__file__).parent
s=p.read_text()
def rep(old,new,count=1):
 global s
 assert s.count(old)==count,(old[:150],s.count(old),count)
 s=s.replace(old,new)
def section(start,end,new):
 global s
 a=s.index(start);b=s.index(end,a+len(start));s=s[:a]+new+s[b:]
rep('    private fun checkAddress(n:NativeEditorIdentity,a:String) {', (here/'OperatorAuthorityStore.kt').read_text()+'\n    private fun checkAddress(n:NativeEditorIdentity,a:String) {')
rep('require(n.park(a).isNotEmpty() || n.norm(a)[2].isEmpty()){"Use a complete, recognizable town and street address"}','if(n.park(a).isEmpty() && n.norm(a)[2].isNotEmpty())authorize("Unusual or incomplete address: $a. Save this exact text as a known-good identity?")')
section('    private fun unique(db:', '    private fun now()', '''    private fun sameIdentity(n:NativeEditorIdentity,a:String,b:String)=key(n,a)==key(n,b)||n.norm(a)[0]==n.norm(b)[0]
    private fun unique(db:SQLiteDatabase,n:NativeEditorIdentity,address:String,except:Long,alsoExcept:Long=0L) {
        checkAddress(n,address)
        val others=rows(db).filter{it.id!=except&&it.id!=alsoExcept}
        // Do not create an ambiguous active primary; a merge or explicit rename is the resolution.
        val primary=others.firstOrNull{sameIdentity(n,it.address,address)}
        check(primary==null){"Address is the primary of #${primary?.id}: ${primary?.address}. Merge the records or rename that primary first; a second active primary cannot be created."}
        val aliases=others.flatMap{e->e.aliases.filter{sameIdentity(n,it,address)}.map{e.id to it}}
        val details=mutableListOf<Pair<Long,String>>()
        db.rawQuery("SELECT location_id,original_address FROM delivery_details WHERE location_id<>? AND location_id<>? ORDER BY location_id,original_address",arrayOf(except.toString(),alsoExcept.toString())).use{while(it.moveToNext())if(!it.isNull(1)&&sameIdentity(n,it.getString(1),address))details.add(it.getLong(0) to it.getString(1))}
        if(aliases.isNotEmpty()||details.isNotEmpty()){
            authorize("Reassign $address to the selected delivery identity.\\nRemove conflicting alternate aliases: "+aliases.joinToString{ "#"+it.first+" "+it.second }.ifEmpty{"None"}+"\\nRemove older conflicting delivery details: "+details.joinToString{"#"+it.first+" "+it.second}.ifEmpty{"None"}+"\\nOther primary locations and coordinates will not change. Previous data is retained in the verified backup and edit history.")
            for((id,a) in aliases)db.execSQL("DELETE FROM aliases WHERE location_id=? AND alias=?",arrayOf(id,a))
            for((id,a) in details){recordDependencies(db,id);db.execSQL("DELETE FROM delivery_details WHERE location_id=? AND original_address=?",arrayOf(id,a))}
        }
    }
    private fun warnAliasIdentity(n:NativeEditorIdentity,e:Entry,a:String){
        val park=n.park(a);val existing=n.park(e.address)
        val unit=Regex("(?:\\\\b(?:apt|unit|lot)\\\\s+[a-z0-9-]+|\\\\b[0-9]+(?:st|nd|rd|th)\\\\s+floor)")
        val p=n.norm(e.address)[0];val q=n.norm(a)[0]
        val towns=n.towns
        val pt=towns.firstOrNull{p.endsWith(" "+it)};val qt=towns.firstOrNull{q.endsWith(" "+it)}
        if(park!=existing||unit.find(p)?.value!=unit.find(q)?.value||pt!=qt)
            authorize("Different park, apartment, floor or municipality in $a and #${e.id}: ${e.address}. Confirm these names refer to the SAME delivery identity. Separate customers should remain separate records.")
    }
''')
# Set auth scope and capture dependent rows around actual transaction only.
rep('                val id=body(db)\n                val after=rows(db)', '''                activeAction.set(action+"\\n"+(liveBackup?.core?:fingerprint(db)))
                acceptedOverrides.set(mutableListOf())
                changedDependencies.set(linkedMapOf())
                val id=body(db)
                val depBefore=changedDependencies.get()?:error("Missing dependency audit")
                val authorizations=acceptedOverrides.get().orEmpty()
                val after=rows(db)''')
rep('||it in confirmedIds}', '||it in confirmedIds||it in depBefore.keys}')
rep('                if(confirmedIds.isNotEmpty())rec.put', '''                if(authorizations.isNotEmpty())rec.put("operator_authorizations",JSONArray(authorizations))
                if(depBefore.isNotEmpty()){
                    val beforeDep=JSONObject();val afterDep=JSONObject()
                    for((depId,records) in depBefore){beforeDep.put(depId.toString(),records);afterDep.put(depId.toString(),dependentRows(db,depId))}
                    rec.put("dependent_before",beforeDep).put("dependent_after",afterDep)
                }
                if(confirmedIds.isNotEmpty())rec.put''')
rep('            } finally {db.endTransaction()}\n        }\n    }\n    private fun nextId', '''            } finally {
                activeAction.remove();acceptedOverrides.remove();changedDependencies.remove()
                db.endTransaction()
            }
        }
    }
    private fun nextId''')
rep('val id=maxOf(max,remembered,historyMax)+1','val id=maxOf(max,remembered,historyMax)+1;check(id in 1L..Int.MAX_VALUE.toLong()){"Location ID outside route lookup range"}')
rep('private fun coords(lat:Double,lon:Double){require(lat.isFinite()&&lon.isFinite()&&lat in 41.0..44.0&&lon in -74.0..-69.0){"Invalid regional coordinates"}}','''private fun coords(lat:Double,lon:Double){require(lat.isFinite()&&lon.isFinite()&&lat in -90.0..90.0&&lon in -180.0..180.0){"Invalid geographic coordinates"}
        if(activeAction.get()!=null&&(lat !in 41.0..43.0||lon !in -74.0..-69.0))authorize("Coordinates $lat, $lon are outside the ordinary service region. Confirm this exact point.")
    }''')
# Strict draft syntax; identity-policy checks are explicit warnings rather than hard vetoes.
section('    private fun validateReviewedSelection(', '    @Synchronized fun addReviewedSelection', '''    private fun validateReviewedSelection(db:SQLiteDatabase,primary:String,aliases:List<String>,raw:String,corrected:Boolean,lat:Double,lon:Double):List<String>{
        check(live){"Production database required"}
        coords(lat,lon)
        val n=identity(db)
        val names=linkedSetOf(primary)
        names.addAll(aliases)
        if(!corrected)names.add(raw)
        require(names.size<=64&&names.all{ReviewedSelectionRules.validText(it)}){"Invalid address/alias text or too many names"}
        require(raw.isNotBlank()&&(!corrected||primary!=raw&&!names.contains(raw))){"Choose a valid correction or keep the ticket address"}
        val strict=runCatching{ReviewedSelectionRules.validate(n,primary,aliases,raw,corrected)}
        if(strict.isFailure)authorize("Manual address/alias policy warning: "+strict.exceptionOrNull()?.message+"\\nProposed primary: "+primary+"\\nNames: "+names.joinToString(" / ")+"\\nConfirm the selected delivery identity and location.")
        for(a in names)unique(db,n,a,0)
        val park=n.park(primary)
        if(park.isNotBlank()){
            var found=false
            db.rawQuery("SELECT pattern,replacement FROM recognition_rules WHERE status='manual_candidate' AND lat IS NOT NULL AND lon IS NOT NULL",null).use{c->
                while(c.moveToNext()){
                    var k=n.park(c.getString(0).replace('*',' ').replace(',',' '))
                    if(k.isBlank())k=n.park(c.getString(1))
                    if(k==park)found=true
                }
            }
            if(found)authorize("An older manual park rule matches $primary. Save the operator's selected location and preserve the historical rule as evidence only?")
        }
        return names.toList()
    }
''')
# All normal alias changes use same explicit identity warning.
rep('current(db,e);val n=identity(db);unique(db,n,a,e.id)','current(db,e);val n=identity(db);warnAliasIdentity(n,e,a);unique(db,n,a,e.id)',3)
# aliasFromTicket has detailed legacy checks; convert warnings to shared policy.
a=s.index('    @Synchronized fun aliasFromTicket');b=s.index('        check(a !in e.aliases',a)
s=s[:a]+'''    @Synchronized fun aliasFromTicket(e:Entry,a:String):Long=write("alias #${e.id}: "+a){db->
        current(db,e);val n=identity(db);warnAliasIdentity(n,e,a);unique(db,n,a,e.id)
'''+s[b:]
# Splitting an alias that normalizes to primary would create ambiguity; move all equivalent alternate aliases when safe.
rep('val k=n.norm(a)[0];check(key(n,a)!=key(n,e.address)&&e.aliases.filter{it!=a}.none{key(n,it)==key(n,a)}){"Alias shares another existing normalized identity; cannot split without resolving all variants"}','''val k=n.norm(a)[0];check(!sameIdentity(n,a,e.address)){"This alias is the same normalized primary identity. Rename the primary first; two indistinguishable delivery keys cannot be saved."}
        val moving=e.aliases.filter{sameIdentity(n,it,a)}
        if(moving.size>1)authorize("Split all matching alias variants into the new location: "+moving.joinToString(" / "))
        recordDependencies(db,e.id)''')
rep('''        db.execSQL("DELETE FROM aliases WHERE alias=? AND location_id=?",arrayOf(a,e.id))
        db.execSQL("INSERT INTO aliases VALUES(?,?)",arrayOf(a,id))
        db.execSQL("UPDATE delivery_details SET location_id=? WHERE original_address=? AND location_id=?",arrayOf(id,a,e.id));id''','''        recordDependencies(db,id)
        for(v in moving){
            db.execSQL("DELETE FROM aliases WHERE alias=? AND location_id=?",arrayOf(v,e.id))
            db.execSQL("INSERT INTO aliases VALUES(?,?)",arrayOf(v,id))
        }
        val matchingDetails=mutableListOf<String>()
        db.rawQuery("SELECT original_address FROM delivery_details WHERE location_id=?",arrayOf(e.id.toString())).use{c->while(c.moveToNext())if(!c.isNull(0)&&sameIdentity(n,c.getString(0),a))matchingDetails.add(c.getString(0))}
        for(v in matchingDetails)db.execSQL("UPDATE delivery_details SET location_id=? WHERE original_address=? AND location_id=?",arrayOf(id,v,e.id))
        id''')
# MassGIS links are many-to-many in real production schema. Identity remains separate.
rep('check(scalar(db,"SELECT count(*) FROM location_massgis_links WHERE massgis_id=?",arrayOf(massgisId.toString()))=="0"){"MassGIS point already linked; review existing location"}','if(scalar(db,"SELECT count(*) FROM location_massgis_links WHERE massgis_id=?",arrayOf(massgisId.toString())).toLong()>0)authorize("MassGIS point #$massgisId is already linked to another delivery location. Share the point without merging delivery identities?")')
rep('check(scalar(db,"SELECT count(*) FROM location_massgis_links WHERE massgis_id=? AND location_id<>?",arrayOf(sourceId.toString(),keep.id.toString()))=="0"){"MassGIS point already linked to another known-good ID"}','if(scalar(db,"SELECT count(*) FROM location_massgis_links WHERE massgis_id=? AND location_id<>?",arrayOf(sourceId.toString(),keep.id.toString())).toLong()>0)authorize("MassGIS point #$sourceId is already linked to another delivery location. Share the point with #${keep.id}?")')
section('    @Synchronized fun merge(keep:', '    @Synchronized fun mergeMassgis', '''    @Synchronized fun merge(keep:Entry,drop:Entry)=write("merge #${drop.id} into #${keep.id}",major=true){db->
        current(db,keep);current(db,drop);require(keep.id!=drop.id)
        requireSharedAllocator(db,drop.id);preserveIdFloor(db)
        val source=dependentRows(db,drop.id);val target=dependentRows(db,keep.id)
        val sourcePark=parkOverride(db,drop.id);val targetPark=parkOverride(db,keep.id)
        val n=identity(db)
        authorize("Merge #${drop.id}: ${drop.address} into #${keep.id}: ${keep.address}. Target coordinates stay unchanged.\\n"+describeDependencies(source)+"\\nMove source addresses and delivery details (target wins exact duplicate details), share MassGIS links, and remove source verification/manual resolution records. Source park classification: "+(sourcePark?:"automatic")+"; target: "+(targetPark?:"automatic")+". Retain target classification when explicitly set, otherwise use source classification. Backup and exact dependent-row history retained.")
        for(a in (drop.aliases+drop.address).distinct())unique(db,n,a,keep.id,drop.id)
        recordDependencies(db,drop.id);recordDependencies(db,keep.id)
        (drop.aliases+drop.address).distinct().forEach{db.execSQL("INSERT OR IGNORE INTO aliases VALUES(?,?)",arrayOf(it,keep.id))}
        db.execSQL("INSERT OR IGNORE INTO delivery_details(location_id,original_address,detail,account_id) SELECT ?,original_address,detail,account_id FROM delivery_details WHERE location_id=?",arrayOf(keep.id,drop.id))
        db.execSQL("INSERT OR IGNORE INTO location_massgis_links(location_id,massgis_id) SELECT ?,massgis_id FROM location_massgis_links WHERE location_id=?",arrayOf(keep.id,drop.id))
        clearDependencies(db,drop.id)
        if(live){
            if(sourcePark!=null&&targetPark==null)db.execSQL("INSERT OR REPLACE INTO metadata(key,value) VALUES(?,?)",arrayOf("native_editor.park."+keep.id,sourcePark))
            db.execSQL("DELETE FROM metadata WHERE key=?",arrayOf("native_editor.park."+drop.id))
        }
        db.execSQL("DELETE FROM aliases WHERE location_id=?",arrayOf(drop.id));db.execSQL("DELETE FROM locations WHERE id=?",arrayOf(drop.id));keep.id
    }
''')
section('    @Synchronized fun delete(e:', '    data class HistoryItem', '''    @Synchronized fun delete(e:Entry)=write("delete #${e.id}: ${e.address}",major=true){db->
        current(db,e);requireSharedAllocator(db,e.id);preserveIdFloor(db)
        val deps=dependentRows(db,e.id)
        if(dependencyCount(deps)>0)authorize("Delete #${e.id}: ${e.address} and its aliases.\\n"+describeDependencies(deps)+"\\nThese dependent records will be removed from the live database. A verified backup and exact editor history will be retained. Other known-good IDs, including apartments at the same address, remain unchanged.")
        recordDependencies(db,e.id);clearDependencies(db,e.id)
        if(live)db.execSQL("DELETE FROM metadata WHERE key=?",arrayOf("native_editor.park."+e.id))
        else if(hasParkTable(db))db.execSQL("DELETE FROM native_editor_park_assignments WHERE location_id=?",arrayOf(e.id))
        db.execSQL("DELETE FROM aliases WHERE location_id=?",arrayOf(e.id));db.execSQL("DELETE FROM locations WHERE id=?",arrayOf(e.id));e.id
    }
''')
# Surgical undo: choose most recent eligible edit for requested ID, skipping already reversed edits.
rep('''        val h=historyRows(db).firstOrNull()?:return@use null
        if(undoEligible(h.record)&&(id==null||mentions(h.record,id)))h else null''','''        val history=historyRows(db)
        val reversed=history.mapNotNull{it.record.optString("action").takeIf{a->a.startsWith("undo edit history #")}?.substringAfterLast('#')?.toLongOrNull()}.toSet()
        history.firstOrNull{it.id !in reversed&&undoEligible(it.record)&&(id==null||mentions(it.record,id))}''')
rep('''        val h=historyRows(db).firstOrNull()?:error("No history")
        check(h.id==expected.id&&h.record.toString()==expected.record.toString()&&undoEligible(h.record)){"Later edits exist or this edit is not eligible for automatic reversal"}''','''        val history=historyRows(db)
        val h=history.firstOrNull{it.id==expected.id}?:error("No history")
        check(h.record.toString()==expected.record.toString()&&undoEligible(h.record)&&history.none{it.record.optString("action")=="undo edit history #"+h.id}){"Edit already reversed or no longer eligible"}
        if(history.firstOrNull()?.id!=h.id)authorize("Reverse historical edit #${h.id}: "+h.record.optString("action")+". Only unchanged affected records can be restored; later unrelated edits remain intact.")''')
rep('''        val all=rows(db).associateBy{it.id};val affected=before.keys
        for(id in affected){''','''        val all=rows(db).associateBy{it.id};val affected=before.keys
        val depBefore=h.record.optJSONObject("dependent_before");val depAfter=h.record.optJSONObject("dependent_after")
        check((depBefore==null)==(depAfter==null)){"Incomplete dependent history"}
        if(depBefore!=null&&depAfter!=null){
            val keys=depBefore.keys()
            while(keys.hasNext()){
                val k=keys.next();val id=k.toLong()
                check(id in affected&&dependentRows(db,id).toString()==depAfter.getJSONObject(k).toString()){"Dependent records changed for #$id; resolve the newer edit before undo"}
                recordDependencies(db,id)
            }
        }
        for(id in affected){''')
# Avoid the legacy delivery alias guard on a specifically snapshotted exact dependency change.
rep('if(removedKeys.isNotEmpty())db.rawQuery','if(removedKeys.isNotEmpty()&&(depBefore==null||!depBefore.has(id.toString())))db.rawQuery')
# After restoring locations, restore exact dependency rows for the affected IDs (including saved MassGIS rows).
rep('''        val final=rows(db).associateBy{it.id}
        for((id,v) in before)''','''        if(depBefore!=null){
            val keys=depBefore.keys()
            while(keys.hasNext()){
                val k=keys.next();val id=k.toLong()
                clearDependencies(db,id);restoreDependencies(db,id,depBefore.getJSONObject(k))
            }
        }
        val final=rows(db).associateBy{it.id}
        for((id,v) in before)''')
# Identify a chosen historical edit by the exact record, not the latest global record.
rep('    @Synchronized fun undoLatest(expected:HistoryItem)', """    @Synchronized fun undoCandidate(raw:String):HistoryItem?=open().use{db->
        val history=historyRows(db)
        val item=history.firstOrNull{it.record.toString()==raw}?:return@use null
        if(undoEligible(item.record)&&history.none{it.record.optString("action")=="undo edit history #"+item.id})item else null
    }
    @Synchronized fun undoLatest(expected:HistoryItem)""")
# Shared MassGIS points are legal; undo should not enforce exclusivity.
rep('''                check(scalar(db,"SELECT count(*) FROM location_massgis_links WHERE massgis_id=? AND location_id<>?",arrayOf(link.toString(),id.toString()))=="0"){"MassGIS link is now used by another location"}
''','')
p.write_text(s)
print("Authority store patched")
# Main activity: one-shot retry tokens, no stale success messages.
s=m.read_text()
rep('private fun <T> productionContextWork(row:org.json.JSONObject,title:String,work:()->T,done:(T)->Unit)', 'private fun <T> productionContextWork(row:org.json.JSONObject,title:String,work:()->T,authorized:Set<String> = emptySet(),done:(T)->Unit)')
s=s.replace('val result=runCatching{work()}\n            runOnUiThread{\n                runCatching{wait.dismiss()}','val result=runCatching{productionContextStore.withAuthorization(authorized,work)}\n            runOnUiThread{\n                runCatching{wait.dismiss()}',1)
rep('result.fold({done(it)},{err->productionContextRecheckOrCancel(row,err.message?:"Database operation failed")})','''result.fold({done(it)},{err->
                    if(err is NativeEditorStore.AuthorizationRequired){
                        val cancel={productionContextReturn(row,false)}
                        productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("Authorization required — "+title)
                            .setMessage(err.explanation+"\\n\\nNothing has been changed yet.")
                            .setNegativeButton("Cancel"){_,_->cancel()}
                            .setPositiveButton("Override and save"){_,_->productionContextWork(row,title,work,authorized+err.token,done)},cancel)
                    }else productionContextRecheckOrCancel(row,"Edit not confirmed as saved: "+(err.message?:"Database operation failed"))
                })''')
rep('private fun editorAction(action:()->Long,after:(Long)->Unit)','private fun editorAction(action:()->Long,authorized:Set<String> = emptySet(),after:(Long)->Unit)')
rep('val result=runCatching{action()}\n            runOnUiThread{if(isDestroyed||productionFinished||isFinishing)return@runOnUiThread;wait.dismiss();editorBusy=false','val result=runCatching{editorStore.withAuthorization(authorized,action)}\n            runOnUiThread{if(isDestroyed||productionFinished||isFinishing)return@runOnUiThread;wait.dismiss();editorBusy=false')
rep('onFailure={editorAlert(it.message?:"Edit failed")})','''onFailure={err->
                    if(err is NativeEditorStore.AuthorizationRequired){
                        editorForeground()
                        val dialog=android.app.AlertDialog.Builder(this).setTitle("Authorization required")
                            .setMessage(err.explanation+"\\n\\nNothing has been changed yet.")
                            .setNegativeButton("Cancel"){_,_->editorReturn()}
                            .setPositiveButton("Override and save"){_,_->editorAction(action,authorized+err.token,after)}
                            .setOnCancelListener{editorReturn()}.create()
                        editorTrackPendingDialog(dialog);dialog.show()
                    }else editorAlert("Edit not confirmed as saved: "+(err.message?:"Edit failed"))
                })''')
# Existing direct reviewed-selection UI becomes an ordinary confirmation followed by store policy warnings.
a=s.index('        val actual=row.optJSONObject("provider_evidence")',s.index('    private fun productionSelectionSave'))
b=s.index('    private fun productionControls(',a)
s=s[:a]+'''        val names=(listOf(primary)+aliases+(if(corrected)emptyList() else listOf(raw))).distinct()
        val msg=primary+"\\n"+productionBrowseCoords(draft.point)+"\\nAliases: "+names.filter{it!=primary}.ifEmpty{listOf("None")}.joinToString("\\n")+
            "\\n\\n"+(if(corrected)"Correct the reviewed ticket to the primary address; the old ticket text is audit evidence only." else "Keep the ticket address.")+
            "\\n\\nConfirm the delivery identity and coordinates. The live database will be checked again and any conflicts will be explained before a write."
        productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("Add known-good location").setMessage(msg)
            .setPositiveButton("Confirm and save"){_,_->
                if(draft!==productionSelection||draft.point!==reviewCustom)return@setPositiveButton
                productionContextWork(row,"Save known-good location",{productionContextStore.addReviewedSelection(primary,aliases,raw,corrected,lat,lon,productionRequestId,source)}){id->
                    productionFinish("database_recheck","Reviewed selection saved; reload and reverify ticket",correctedAddress=if(corrected)primary else null,selectionId=id)
                }
            }.setNegativeButton("Back"){_,_->back()},back)
    }

'''+s[b:]
# UI warnings and service-region authorization.
rep('The production editor will refuse deletion if dependent records would be lost.','Any dependent records will be described in a separate authorization dialog.')
rep('Dependent evidence or conflicting identities will block the merge.','Dependent records and conflicting identities will be explained before saving.')
rep('Evidence-bearing sources are held.','Dependent records will be explained before saving.')
rep('Evidence-bearing locations are held.','Dependent records require explicit authorization.')
rep('lat.isFinite() && lon.isFinite() && lat in 41.0..44.0 && lon in -74.0..-69.0','lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0')
rep('''        productionForeground()
        productionFinish("approved","",chosen)''','''        productionForeground()
        if(lat !in 41.0..43.0||lon !in -74.0..-69.0){
            android.app.AlertDialog.Builder(this).setTitle("Authorization required — outside service region")
                .setMessage("Selected coordinates: $lat, $lon\\nConfirm that this is the intended delivery point outside the usual service region.")
                .setNegativeButton("Cancel"){_,_->productionPanel(row)}
                .setPositiveButton("Override and approve"){_,_->if(reviewCustom===chosen&&!productionFinished&&row===productionRow)productionFinish("approved","operator_authorized_outside_service_region",chosen)}.show()
        }else productionFinish("approved","",chosen)''')
s=s.replace("Invalid service-region coordinates","Invalid geographic coordinates").replace("Enter valid service-region decimal coordinates","Enter valid geographic decimal coordinates")
# Allow a selected older eligible edit from either history list, after exact snapshot checks.
rep('    private fun editorLocationHistory(e:NativeEditorStore.Entry){', """    private fun editorHistoryDetail(raw:String){
        editorForeground()
        val h=editorStore.undoCandidate(raw)
        val message=productionReadableHistory(raw)+"\\n\\nFull evidence:\\n"+runCatching{org.json.JSONObject(raw).toString(2)}.getOrDefault(raw)
        val b=android.app.AlertDialog.Builder(this).setTitle("Location edit history").setMessage(message)
            .setNegativeButton("Back"){_,_->editorReturn()}.setOnCancelListener{editorReturn()}
        if(h!=null)b.setPositiveButton("Undo this edit"){_,_->editorUndo(h)}
        val dialog=b.create();if(h!=null)editorTrackPendingDialog(dialog);dialog.show()
    }
    private fun editorLocationHistory(e:NativeEditorStore.Entry){""")
rep('editorAlert(productionReadableHistory(raw)+"\\n\\nFull evidence:\\n"+runCatching{org.json.JSONObject(raw).toString(2)}.getOrDefault(raw))','editorHistoryDetail(raw)',2)
rep('editorConfirm("Undo latest edit",','editorConfirm("Undo selected edit",')
# Keep the established editor handoff lifecycle, and expose the authorization summary.
rep('        if(j.has("evidence"))out.append', """        val approvals=j.optJSONArray("operator_authorizations")
        if(approvals!=null&&approvals.length()>0){
            out.append("\\n\\nOperator-authorized overrides:")
            for(i in 0 until approvals.length())out.append("\\n").append(approvals.optString(i))
        }
        if(j.has("dependent_before"))out.append("\\nPrevious dependent records archived in full edit evidence.")
        if(j.has("evidence"))out.append""")
s=s.replace("Later edits, reused IDs, alias conflicts or changed evidence prevent recovery.", "Only changes to affected records, reused IDs, conflicting identities or changed evidence prevent recovery.")
# On the real build, change both visible version labels as well as versionName.
if g:
    assert s.count("15.6.50")==2
    s=s.replace("15.6.50","15.6.51")
# Version change applied after all earlier build patches.
m.write_text(s)
if g:
 t=g.read_text();assert 'versionName "15.6.50"' in t;t,n=re.subn(r'(?m)^(\s*versionName\s+)[^\n]+',r'\g<1>"15.6.51"',t);assert n==1,n;g.write_text(t)
 print("Version 15.6.51")
print("Operator confirmation paths patched.")
