    // Live contextual maintenance for the exact ticket being verified. Never use reviewDb().
    private val productionContextStore by lazy {
        NativeEditorStore(java.io.File(filesDir,"known_good_editor_test").apply{mkdirs()},true)
    }
    private var productionContextBusy=false
    private var productionContextDialog:android.app.Dialog?=null
    private data class ContextPicker(val entry:NativeEditorStore.Entry,val alias:String?,val saved:org.json.JSONObject?,val fromMap:Boolean)
    private data class ContextPreview(val entry:NativeEditorStore.Entry,val first:org.json.JSONObject,val second:org.json.JSONObject,
        val firstLabel:String,val secondLabel:String,val title:String,val message:String,val saved:org.json.JSONObject?,val action:()->Long)
    private var productionContextPicker:ContextPicker?=null
    private var productionContextPreview:ContextPreview?=null
    private fun productionContextActive(row:org.json.JSONObject)=productionMode && productionCanEditDatabase &&
        !productionFinished && !isFinishing && !isDestroyed && row===productionRow &&
        activeOfficeReview?.get()===this && productionTicket!=null && productionEditorToken==null && !productionEditorTransition
    private fun productionContextAvailable(row:org.json.JSONObject)=productionContextActive(row) &&
        !productionContextBusy && productionContextPicker==null && productionContextPreview==null &&
        !productionTicketBusy && !productionSearchBusy && pickerRow==null
    private fun productionContextPoint(e:NativeEditorStore.Entry)=org.json.JSONObject().put("location_id",e.id)
        .put("label","#${e.id} ${e.address}").put("lat",e.lat).put("lon",e.lon).put("color",productionKnownColor)
    private fun productionContextSnapshotMatch(p:KnownGoodReferenceSnapshot.Point,e:NativeEditorStore.Entry)=
        p.id==e.id && p.address==e.address && p.lat==e.lat && p.lon==e.lon && p.verifiedBy==e.by &&
        p.verifiedDate==e.date && p.aliases.toSet()==e.aliases.toSet()
    private fun productionContextCloseDialog(){
        val previous=productionContextDialog
        productionContextDialog=null
        runCatching{previous?.dismiss()}
    }
    private fun productionContextShow(row:org.json.JSONObject,b:android.app.AlertDialog.Builder,back:()->Unit){
        if(!productionContextActive(row))return
        productionContextCloseDialog()
        val d=b.create()
        productionContextDialog=d
        d.setOnDismissListener{if(productionContextDialog===d)productionContextDialog=null}
        d.setOnCancelListener{if(productionContextActive(row))back()}
        d.show()
    }
    private fun productionContextMenu(row:org.json.JSONObject,title:String,message:String,items:List<Pair<String,()->Unit>>,back:()->Unit){
        if(!productionContextActive(row))return
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(20,12,20,12)}
        if(message.isNotBlank())panel.addView(android.widget.TextView(this).apply{text=message;textSize=16f;setPadding(4,4,4,16)})
        items.forEach{(label,action)->
            panel.addView(android.widget.Button(this).apply{text=label;setAllCaps(false);setOnClickListener{
                productionContextCloseDialog()
                if(productionContextActive(row))action()
            }})
        }
        productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle(title)
            .setView(android.widget.ScrollView(this).apply{addView(panel)})
            .setNegativeButton("Back"){_,_->back()},back)
    }
    private fun productionContextReturn(row:org.json.JSONObject,fromMap:Boolean){
        if(!productionContextActive(row))return
        productionContextCloseDialog()
        if(fromMap)reviewMap(row,reviewCustom,false) else productionPanel(row)
    }
    private fun productionContextRecheckOrCancel(row:org.json.JSONObject,message:String){
        if(!productionContextActive(row))return
        // Even a reported write failure can follow a committed transaction. Never approve stale evidence.
        productionContextBusy=true
        productionPanel(row)
        productionContextCloseDialog()
        val d=android.app.AlertDialog.Builder(this).setTitle("Fresh verification required")
            .setMessage(message+"\n\nReload the database and reverify this ticket, or stop verification.")
            .setPositiveButton("Reverify ticket"){_,_->productionFinish("database_recheck","Contextual database maintenance requires fresh evidence")}
            .setNegativeButton("Cancel verification"){_,_->productionFinish("cancelled","Contextual maintenance not verified")}
            .setCancelable(false).create()
        productionContextDialog=d;d.show()
    }
    private fun <T> productionContextWork(row:org.json.JSONObject,title:String,work:()->T,done:(T)->Unit){
        if(!productionContextAvailable(row))return
        productionContextBusy=true
        productionContextCloseDialog()
        productionForeground()
        productionPanel(row)
        val wait=android.app.ProgressDialog.show(this,title,"Please wait…",true,false)
        productionContextDialog=wait
        Thread{
            val result=runCatching{work()}
            runOnUiThread{
                runCatching{wait.dismiss()}
                if(productionContextDialog===wait)productionContextDialog=null
                productionContextBusy=false
                if(!productionContextActive(row))return@runOnUiThread
                result.fold({done(it)},{err->productionContextRecheckOrCancel(row,err.message?:"Database operation failed")})
            }
        }.start()
    }
    private fun productionContextWrite(row:org.json.JSONObject,title:String,action:()->Long){
        productionContextWork(row,title,action){id->
            routeDiag("office contextual database edit committed id="+id)
            productionFinish("database_recheck","Known-good database changed; reload and reverify original ticket")
        }
    }
    private fun productionContextConfirm(row:org.json.JSONObject,title:String,message:String,back:()->Unit,action:()->Long){
        if(!productionContextAvailable(row))return
        productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("Confirm and save"){_,_->productionContextWrite(row,title,action)}
            .setNegativeButton("Back"){_,_->back()},back)
    }
    private fun productionContextOpen(row:org.json.JSONObject,p:KnownGoodReferenceSnapshot.Point,fromMap:Boolean){
        productionContextWork(row,"Open known-good location",{
            val entry=productionContextStore.entries().singleOrNull{it.id==p.id}?:error("Location no longer exists")
            check(productionContextSnapshotMatch(p,entry)){"Location changed since the ticket snapshot"}
            entry
        }){e->productionContextManage(row,e,fromMap)}
    }
    private fun productionContextManage(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean){
        if(!productionContextAvailable(row))return
        productionForeground()
        val back={productionKnownNearbyDialog(row,fromMap)}
        val reopen={productionContextManage(row,e,fromMap)}
        val ticket=row.getString("address")
        val items=mutableListOf<Pair<String,()->Unit>>()
        if(ticket!=e.address && ticket !in e.aliases)items.add("Add current address as alias" to {
            productionContextConfirm(row,"Add current ticket address as alias",
                "Ticket: $ticket\n\nExisting location #${e.id}: ${e.address}\n${e.lat}, ${e.lon}\n\nConfirm these are the same delivery location. The existing primary address and coordinates stay unchanged. Tasker will reverify the ticket.",
                reopen){productionContextStore.aliasFromTicket(e,ticket)}
        }) else items.add("Current ticket address already belongs to this location — reverify" to {
            productionFinish("database_recheck","Current ticket already belongs to this location; fresh lookup requested")
        })
        items.add("Location details / aliases" to {productionContextDetails(row,e,fromMap)})
        items.add("Manage aliases" to {productionContextAliases(row,e,fromMap)})
        items.add("View on map" to {productionContextView(row,e)})
        items.add("Location View" to {productionContextCloseDialog();productionLocationView(row,productionContextPoint(e),fromMap)})
        items.add("Merge another location into this one" to {productionContextMerge(row,e,fromMap)})
        items.add("Relocate to saved selection" to {
            val selected=reviewCustom
            if(selected==null || !productionValid(selected.optDouble("lat"),selected.optDouble("lon"))){
                productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("No saved coordinate selection")
                    .setMessage("Select a delivery coordinate before opening this command, or choose Move to new location to pick coordinates now.")
                    .setPositiveButton("Pick on map"){_,_->productionContextPick(row,e,null,fromMap)}
                    .setNegativeButton("Back"){_,_->reopen()},reopen)
            }else productionContextMovePreview(row,e,null,selected.optDouble("lat"),selected.optDouble("lon"),selected)
        })
        items.add("Move to new location" to {productionContextPick(row,e,null,fromMap)})
        items.add("Undo latest merge" to {productionContextUndoMerge(row,e,fromMap)})
        items.add("Delete this location" to {
            productionContextConfirm(row,"Delete known-good location",
                "Delete #${e.id} — ${e.address}\n\nAliases:\n"+e.aliases.joinToString("\n")+
                "\n\nThis removes the verified location. The production editor will refuse deletion if dependent records would be lost.",reopen){productionContextStore.delete(e)}
        })
        productionContextMenu(row,"Manage known-good location #${e.id}",
            "${e.address}\n${e.lat}, ${e.lon}\n\nCurrent ticket: $ticket",items,back)
    }
    private fun productionContextView(row:org.json.JSONObject,e:NativeEditorStore.Entry){
        if(!productionContextAvailable(row))return
        productionKnownEnabled=true;productionKnownState="ready";reviewHidden.remove(productionKnownColor)
        reviewMap(row,reviewCustom,false)
        mAidlHelper?.setMapLocation(e.lat,e.lon,19,0f,true)
    }
    private fun productionContextDetails(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean){
        val back={productionContextManage(row,e,fromMap)}
        productionContextMenu(row,"Location details #${e.id}",
            "${e.address}\n${e.lat}, ${e.lon}\n\nVerification: ${e.by.ifBlank{"Not recorded"}}\nDate: ${e.date.ifBlank{"Not recorded"}}\n\nAliases:\n"+e.aliases.joinToString("\n"),
            listOf("Manage aliases" to {productionContextAliases(row,e,fromMap)},
                "History" to {productionContextHistory(row,e,fromMap)},
                "View on map" to {productionContextView(row,e)},
                "Location View" to {productionLocationView(row,productionContextPoint(e),fromMap)}),back)
    }
    private fun productionContextHistory(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean){
        productionContextWork(row,"Location history",{productionContextStore.historyFor(e.id)}){history->
            val back={productionContextDetails(row,e,fromMap)}
            val display=history.map{runCatching{org.json.JSONObject(it).toString(2)}.getOrDefault(it)}
            productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("History #${e.id}")
                .setMessage(if(display.isEmpty())"No recorded edits" else display.joinToString("\n\n"))
                .setPositiveButton("Back"){_,_->back()},back)
        }
    }
    private fun productionContextAliases(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean){
        val back={productionContextManage(row,e,fromMap)}
        val items=mutableListOf<Pair<String,()->Unit>>()
        items.add("Add alias" to {productionContextAliasInput(row,e,e.address,null,false,fromMap)})
        items.add("Rename primary (keep old address as alias)" to {productionContextAliasInput(row,e,e.address,null,true,fromMap)})
        items.add("Create new alias from this address: ${e.address}" to {productionContextAliasInput(row,e,e.address,null,false,fromMap)})
        e.aliases.filter{it!=e.address}.forEach{alias->
            items.add(alias to {productionContextAliasActions(row,e,alias,fromMap)})
        }
        productionContextMenu(row,"Manage aliases #${e.id}","Primary address: ${e.address}",items,back)
    }
    private fun productionContextAliasActions(row:org.json.JSONObject,e:NativeEditorStore.Entry,alias:String,fromMap:Boolean){
        val back={productionContextAliases(row,e,fromMap)}
        productionContextMenu(row,"Alias",alias+"\n\nLocation #${e.id}: ${e.address}",listOf(
            "Set as primary address" to {productionContextConfirm(row,"Set primary address",
                "Make $alias the primary address of #${e.id}?\nThe old primary remains an alias; coordinates stay unchanged.",back){productionContextStore.promoteAlias(e,alias)}},
            "Create new alias from this address" to {productionContextAliasInput(row,e,alias,null,false,fromMap)},
            "Edit existing alias" to {productionContextAliasInput(row,e,alias,alias,false,fromMap)},
            "Remove alias" to {productionContextConfirm(row,"Remove alias","Remove $alias from location #${e.id}? The primary and coordinates stay unchanged.",back){productionContextStore.removeAlias(e,alias)}},
            "Move alias to separate location" to {productionContextPick(row,e,alias,fromMap)}
        ),back)
    }
    private fun productionContextAliasInput(row:org.json.JSONObject,e:NativeEditorStore.Entry,base:String,old:String?,rename:Boolean,fromMap:Boolean){
        val back={productionContextAliases(row,e,fromMap)}
        val title=if(rename)"Rename primary" else if(old!=null)"Edit existing alias" else "Create new alias from this address"
        val field=android.widget.EditText(this).apply{setSingleLine(true);setText(base);setSelection(text.length)}
        val builder=android.app.AlertDialog.Builder(this).setTitle(title)
            .setMessage("Location #${e.id}: ${e.address}\nEdit the existing text below.").setView(field)
            .setPositiveButton("Continue",null).setNegativeButton("Back"){_,_->back()}
        productionContextShow(row,builder,back)
        val d=productionContextDialog as? android.app.AlertDialog?:return
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            if(!productionContextAvailable(row))return@setOnClickListener
            val a=field.text.toString().trim()
            if(a.isBlank()||a==base||a==e.address||a in e.aliases){field.error="Enter a new address";return@setOnClickListener}
            val currentTicket=a==row.getString("address")
            if(currentTicket&&(old!=null||rename)){field.error="Add current address as alias first to validate the ticket identity";return@setOnClickListener}
            val message=if(rename)"Change primary from ${e.address} to $a; retain old primary as alias."
                else if(old!=null)"Replace alias $old with $a." else "Add $a as an alias."
            productionContextConfirm(row,title,message+"\n\nLocation #${e.id}\nCoordinates stay unchanged.",back){
                if(currentTicket)productionContextStore.aliasFromTicket(e,a)
                else if(rename)productionContextStore.rename(e,a)
                else productionContextStore.alias(e,a,old)
            }
        }
    }
    private fun productionContextMerge(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean){
        val back={productionContextManage(row,e,fromMap)}
        productionContextWork(row,"Find merge locations",{
            val refs=productionKnownPoints.orEmpty().associateBy{it.id}
            val nearby=productionKnownNearby(row).map{it.id}.toSet()
            val radius=reviewDistance("nearby_m",30f)
            productionContextStore.entries().filter{it.id!=e.id}.mapNotNull{other->
                val d=FloatArray(1);android.location.Location.distanceBetween(e.lat,e.lon,other.lat,other.lon,d)
                if((other.id in nearby||d[0]<=radius)&&refs[other.id]?.let{productionContextSnapshotMatch(it,other)}==true)other to d[0] else null
            }.sortedBy{it.second}
        }){choices->
            productionContextMenu(row,"Merge into #${e.id}",
                "Keep: ${e.address}\nSelect the other verified location to compare. "+if(choices.isEmpty())"No other unchanged location within the nearby radius." else "",
                choices.map{(drop,distance)->"#${drop.id} · ${drop.address} · ${distance.toInt()} m" to {
                    productionContextStartPreview(row,ContextPreview(e,productionContextPoint(e),productionContextPoint(drop),
                        "KEEP 1 — #${e.id} ${e.address}","MERGE 2 — #${drop.id} ${drop.address}","Merge locations",
                        "Keep #${e.id}: ${e.address}\n${e.lat}, ${e.lon}\n\nMerge #${drop.id}: ${drop.address}\n${drop.lat}, ${drop.lon}\n\nRetain location 1 and transfer location 2 addresses. Dependent evidence or conflicting identities will block the merge.",
                        reviewCustom){productionContextStore.merge(e,drop)})
                }},back)
        }
    }
    private fun productionContextUndoMerge(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean){
        val back={productionContextManage(row,e,fromMap)}
        productionContextWork(row,"Check latest merge",{productionContextStore.latestUndo(e.id)?.takeIf{it.record.optString("action").startsWith("merge #")}}){h->
            if(h==null)productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("No eligible latest merge")
                .setMessage("Undo is only available for the latest eligible production edit affecting this location, and only if that edit is a merge. Later edits are not overwritten.")
                .setPositiveButton("Back"){_,_->back()},back)
            else productionContextConfirm(row,"Undo latest merge",h.record.optString("action")+"\nRestore the preceding locations and aliases if the stored snapshots still match.",back){productionContextStore.undoLatest(h)}
        }
    }
    private fun productionContextPick(row:org.json.JSONObject,e:NativeEditorStore.Entry,alias:String?,fromMap:Boolean){
        if(!productionContextAvailable(row))return
        productionContextCloseDialog()
        productionContextPicker=ContextPicker(e,alias,reviewCustom,fromMap)
        reviewPicker(row)
    }
    private fun productionContextPickerFailed(row:org.json.JSONObject):Boolean{
        val p=productionContextPicker?:return false
        productionContextPicker=null;reviewCustom=p.saved
        if(productionContextActive(row)){productionForeground();productionContextManage(row,p.entry,p.fromMap)}
        return true
    }
    private fun productionContextPickerReturned(row:org.json.JSONObject,code:Int,data:Intent?,token:String?,lat:Double,lon:Double):Boolean{
        val p=productionContextPicker?:return false
        productionContextPicker=null
        reviewCustom=p.saved
        if(!productionContextActive(row))return true
        if(code==RESULT_OK && token!=null && data?.getStringExtra("request_id")==token && productionValid(lat,lon)){
            productionContextMovePreview(row,p.entry,p.alias,lat,lon,p.saved)
        }else{
            if(code==RESULT_OK)Toast.makeText(this,"Picker response rejected; no database change",Toast.LENGTH_LONG).show()
            productionForeground();productionContextManage(row,p.entry,p.fromMap)
        }
        return true
    }
    private fun productionContextMovePreview(row:org.json.JSONObject,e:NativeEditorStore.Entry,alias:String?,lat:Double,lon:Double,saved:org.json.JSONObject?){
        if(!productionContextAvailable(row)||!productionValid(lat,lon))return
        val name=alias?:e.address
        val title=if(alias==null)"Move known-good location" else "Move alias to separate location"
        val newPt=org.json.JSONObject().put("label","Proposed: $name").put("lat",lat).put("lon",lon).put("color","#c92b52")
        productionContextStartPreview(row,ContextPreview(e,productionContextPoint(e),newPt,"CURRENT 1 — #${e.id} ${e.address}","NEW 2 — $name",title,
            "Current: ${e.lat}, ${e.lon}\nProposed: $lat, $lon\n\n"+if(alias==null)"Move the entire location including its aliases." else "Create a separate location for $alias; retain the other addresses at location #${e.id}.",saved){
                if(alias==null)productionContextStore.relocate(e,lat,lon)else productionContextStore.split(e,alias,lat,lon)
            })
    }
    private fun productionContextStartPreview(row:org.json.JSONObject,p:ContextPreview){
        if(!productionContextAvailable(row))return
        productionContextCloseDialog()
        productionContextPreview=p;reviewMergePair=p.first to p.second
        productionKnownRemove()
        reviewMap(row,null,true)
    }
    private fun productionContextCancelPreview(row:org.json.JSONObject){
        val p=productionContextPreview?:return
        productionContextPreview=null;reviewMergePair=null
        reviewCustom=p.saved
        reviewMap(row,p.saved,false)
    }
    private fun productionContextControls(row:org.json.JSONObject,control:(String,()->Unit)->android.widget.TextView,fromMap:Boolean):Boolean{
        if(productionContextBusy||productionContextPicker!=null){
            control("Known-good maintenance in progress — no coordinate approval"){ }
            return true
        }
        val p=productionContextPreview?:return false
        control(p.firstLabel+"\n"+p.first.getDouble("lat")+", "+p.first.getDouble("lon")){}.setTextColor(0xff69d391.toInt())
        control(p.secondLabel+"\n"+p.second.getDouble("lat")+", "+p.second.getDouble("lon")){}.setTextColor(0xffe88a9e.toInt())
        if(fromMap){
            control("Fit comparison"){reviewMap(row,null,true)}
            control("Confirm "+p.title.lowercase(java.util.Locale.US)){
                if(!productionContextActive(row)||productionContextPreview!==p)return@control
                productionForeground()
                val back={if(productionContextActive(row)&&productionContextPreview===p)reviewMap(row,null,false)}
                productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle(p.title).setMessage(p.message)
                    .setPositiveButton("Confirm and save"){_,_->
                        if(productionContextActive(row)&&productionContextPreview===p){
                            productionContextPreview=null;reviewMergePair=null
                            productionContextWrite(row,p.title,p.action)
                        }
                    }.setNegativeButton("Back to comparison"){_,_->back()},back)
            }
        }else control("Show comparison in OsmAnd"){reviewMap(row,null,true)}
        control("Cancel comparison — no change"){productionContextCancelPreview(row)}
        return true
    }
