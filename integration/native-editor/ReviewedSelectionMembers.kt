    // Draft identity belongs to the selected red point, not to a provider marker or a saved record.
    private data class ReviewedSelection(var point:org.json.JSONObject,var primary:String,val aliases:MutableList<String> = mutableListOf(),var corrected:Boolean?=null)
    private var productionSelection:ReviewedSelection?=null
    private var productionSelectionAdjusting=false
    private val productionSelectionCanEdit get()=productionCanEditDatabase&&productionCanCorrect&&intent.getBooleanExtra("allow_selection_identity_editor",false)
    private fun productionSelectionOnMap(custom:org.json.JSONObject?){
        val draft=productionSelection?:return
        if(productionContextPreview!=null)return
        if(custom!==draft.point){
            productionSelection=null
            if(custom!=null)Toast.makeText(this,"New point selected; previous unsaved address edits cleared",Toast.LENGTH_LONG).show()
        }
    }
    private fun productionSelectionBack(row:org.json.JSONObject,fromMap:Boolean){
        productionContextReturn(row,fromMap)
    }
    private fun productionSelectionEditor(row:org.json.JSONObject,selected:org.json.JSONObject,fromMap:Boolean){
        if(!productionContextAvailable(row)||selected!==reviewCustom)return
        if(!productionSelectionCanEdit){
            productionForeground()
            productionBrowseMessage(row,"Edit selection","Install the matching Oil Route Choose Address Method task to edit names and aliases with this selected point."){productionSelectionBack(row,fromMap)}
            return
        }
        // Reuse the original map-first address-entry layout, nearby distances and editable suggestion text.
        productionForeground();productionContextCloseDialog()
        val prior=productionSelection
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(10),editorDp(10),editorDp(10),editorDp(10))}
        val input=android.widget.EditText(this).apply{hint="Start typing number, street, town or lot";setSingleLine(true);setText(prior?.primary.orEmpty())}
        val count=android.widget.TextView(this);val list=android.widget.ListView(this)
        val adapter=android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,mutableListOf<String>());list.adapter=adapter
        panel.addView(input);panel.addView(count);panel.addView(list,android.widget.LinearLayout.LayoutParams(-1,editorDp(330)))
        val back={productionSelectionBack(row,fromMap)}
        val b=android.app.AlertDialog.Builder(this).setTitle("Address near selected point — edit before saving").setView(panel).setNegativeButton("Back"){_,_->back()}.setPositiveButton("Use entered address",null)
        productionContextShow(row,b,back)
        val dialog=productionContextDialog as? android.app.AlertDialog?:return
        var suggestions=emptyList<NativeEditorStore.Suggestion>();var gen=0;var filling=false
        fun refresh(){
            if(filling)return
            val q=input.text.toString().trim();val g=++gen;val reverse=q.length<2
            count.text=if(reverse)"Finding nearby offline addresses…" else "Searching offline…"
            productionHandler.postDelayed({
                if(g!=gen||!dialog.isShowing||!productionContextActive(row))return@postDelayed
                Thread{
                    val result=runCatching{
                        val entries=productionContextStore.entries()
                        if(reverse){
                            val lat=selected.getDouble("lat");val lon=selected.getDouble("lon")
                            val local=productionContextStore.nearbyMassgis(lat,lon,500.0,60)
                            val gis=if(local.isEmpty())productionContextStore.nearbyMassgis(lat,lon,1500.0,30)else local
                            val known=entries.map{e->val d=FloatArray(1);android.location.Location.distanceBetween(lat,lon,e.lat,e.lon,d);NativeEditorStore.Suggestion(e.address,e.lat,e.lon,"Known good #"+e.id,-e.id,d[0])}.filter{(it.distance?:Float.MAX_VALUE)<=500f}.sortedBy{it.distance}.take(30)
                            (gis+known).sortedBy{it.distance}
                        }else{
                            val known=entries.map{e->e to NativeEditorUiRules.addressRank(q,(listOf(e.address)+e.aliases).distinct(),e.id,"")}.filter{it.second>=0}.sortedBy{it.second}.take(30).map{it.first}
                                .map{NativeEditorStore.Suggestion(it.address,it.lat,it.lon,"Known good #"+it.id,-it.id)}
                            known+productionContextStore.suggestions(q)
                        }
                    }
                    runOnUiThread{if(g!=gen||!dialog.isShowing||!productionContextActive(row))return@runOnUiThread
                        suggestions=result.getOrElse{emptyList()};adapter.clear();adapter.addAll(suggestions.map{it.address+"\n"+it.label+(it.distance?.let{d->" • "+d.toInt()+" m"}?:"")});count.text="${suggestions.size} shown"+(if(reverse)" • nearest first; red point stays fixed" else "")+if(result.isFailure)" • Search failed" else ""
                    }
                }.start()
            },220L)
        }
        input.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()};override fun afterTextChanged(s:android.text.Editable?){} })
        list.setOnItemClickListener{_,_,i,_->
            val p=suggestions.getOrNull(i)?:return@setOnItemClickListener
            filling=true;gen++;input.setText(p.address);input.setSelection(input.text.length);filling=false;count.text="Edit the suggested address, then choose Use entered address."
        }
        dialog.getButton(-1).setOnClickListener{
            if(!productionContextAvailable(row)||selected!==reviewCustom)return@setOnClickListener
            val a=input.text.toString().trim()
            if(!ReviewedSelectionRules.validText(a)){input.error="Enter a complete address";return@setOnClickListener}
            val draft=prior?:ReviewedSelection(selected,a)
            if(draft.primary!=a){draft.primary=a;draft.aliases.remove(a);draft.corrected=null}
            if(a==row.getString("address"))draft.corrected=false
            productionSelection=draft
            productionContextCloseDialog();productionSelectionAliases(row,draft,fromMap)
        }
        refresh()
    }
    private fun productionSelectionInput(row:org.json.JSONObject,draft:ReviewedSelection,fromMap:Boolean,title:String,base:String,apply:(String)->Unit){
        val back={productionSelectionAliases(row,draft,fromMap)}
        val field=android.widget.EditText(this).apply{setSingleLine(true);setText(base);setSelection(text.length)}
        productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle(title).setView(field).setPositiveButton("Continue",null).setNegativeButton("Back"){_,_->back()},back)
        val d=productionContextDialog as? android.app.AlertDialog?:return
        d.getButton(-1).setOnClickListener{
            val a=field.text.toString().trim()
            if(!ReviewedSelectionRules.validText(a)||a==draft.primary||a in draft.aliases){field.error="Enter a different complete address";return@setOnClickListener}
            apply(a);productionContextCloseDialog();back()
        }
    }
    private fun productionSelectionAliases(row:org.json.JSONObject,draft:ReviewedSelection,fromMap:Boolean){
        if(!productionContextAvailable(row)||draft!==productionSelection||draft.point!==reviewCustom)return
        productionForeground()
        val back={productionSelectionBack(row,fromMap)}
        val reopen={productionSelectionAliases(row,draft,fromMap)}
        val raw=row.getString("address")
        val commands=mutableListOf<Pair<String,()->Unit>>()
        commands.add("Edit primary address" to {productionSelectionEditor(row,draft.point,fromMap)})
        commands.add("Add alias" to {productionSelectionInput(row,draft,fromMap,"New alias",draft.primary){draft.aliases.add(it)}})
        commands.add("Rename primary (keep old as alias)" to {productionSelectionInput(row,draft,fromMap,"Primary address",draft.primary){a->draft.aliases.add(draft.primary);draft.primary=a;draft.corrected=if(a==raw)false else null}})
        commands.add("Create new alias from this address" to {productionSelectionInput(row,draft,fromMap,"New alias",draft.primary){draft.aliases.add(it)}})
        for(a in draft.aliases.toList())commands.add(a to {
            productionContextMenu(row,draft.primary+" — Alias: "+a,"Coordinates stay unchanged.",listOf(
                "Create new alias from this address" to {productionSelectionInput(row,draft,fromMap,"New alias",a){draft.aliases.add(it)}},
                "Edit alias" to {productionSelectionInput(row,draft,fromMap,"Edit alias",a){v->draft.aliases[draft.aliases.indexOf(a)]=v}},
                "Make alias primary (keep old primary as alias)" to {draft.aliases.remove(a);draft.aliases.add(draft.primary);draft.primary=a;draft.corrected=if(a==raw)false else null;reopen()},
                "Remove alias" to {draft.aliases.remove(a);reopen()}
            ),reopen)
        })
        if(draft.primary!=raw)commands.add("Ticket address — keep or correct" to {
            productionContextMenu(row,"Ticket address","Original: "+raw+"\nProposed primary: "+draft.primary+"\nOnly correct the ticket after checking its original photo.",listOf(
                "Keep ticket address as alias" to {draft.corrected=false;reopen()},
                "Correct ticket address to proposed primary" to {draft.corrected=true;draft.aliases.remove(raw);reopen()}
            ),reopen)
        })
        commands.add("Back to map" to back)
        val choice=when(draft.corrected){true->"Correct ticket to proposed primary (old text will not be saved as alias)";false->if(draft.primary==raw)"Keep ticket address" else "Keep ticket address as alias";null->"Choose whether this is an alias or a ticket correction"}
        productionContextMenu(row,draft.primary+" — primary / aliases",productionBrowseCoords(draft.point)+"\n"+choice+"\nUnsaved — coordinates stay fixed.",commands,back)
    }
    private fun productionSelectionSave(row:org.json.JSONObject,draft:ReviewedSelection){
        if(!productionContextAvailable(row)||!productionSelectionCanEdit||draft!==productionSelection||draft.point!==reviewCustom)return
        productionForeground()
        val back={productionSelectionAliases(row,draft,true)}
        if(productionKnownPoints?.size!=intent.getIntExtra("known_good_snapshot_count",-1)){
            productionBrowseMessage(row,"Known-good reference unavailable","Reopen this ticket with a valid known-good reference before making database changes.",back);return
        }
        val raw=row.getString("address")
        val corrected=draft.corrected
        if(corrected==null){productionBrowseMessage(row,"Ticket address","Choose whether to retain the ticket address as an alias or correct it first.",back);return}
        val primary=draft.primary;val aliases=draft.aliases.toList()
        val lat=draft.point.getDouble("lat");val lon=draft.point.getDouble("lon")
        val source=draft.point.optString("source_label","Manual map")
        val actual=row.optJSONObject("provider_evidence")?.optJSONObject("actual")
        val blocker=actual?.optString("review_blocker").orEmpty()
        if(blocker in setOf("multiple_known_good","manual_rule_conflict","manual_override_candidate")||actual?.optString("reason")=="account/address conflict"||actual?.optString("status") in setOf("known_good","manual_override_candidate")){
            productionBrowseMessage(row,"Existing verification conflict","Resolve the existing location or manual rule in the known-good editor; this action cannot create a conflicting new location.",back);return
        }
        productionBrowseRead(row,"Verify proposed address",{productionContextStore.reviewSelectionCheck(primary,aliases,raw,corrected,lat,lon)},back){names->
            val msg=primary+"\n"+productionBrowseCoords(draft.point)+"\nAliases: "+names.drop(1).ifEmpty{listOf("None")}.joinToString("\n")+
                "\n\n"+(if(corrected)"Correct the reviewed ticket to the primary address. Confirm against its original photo; the incorrect text is audit evidence only." else "Keep the ticket address.")+
                "\n\nConfirm the delivery identity and coordinates. This writes to the live production database after a verified permanent backup, then reloads and reverifies the ticket."
            productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("Add known-good location").setMessage(msg)
                .setPositiveButton("Confirm and save"){_,_->
                    if(draft!==productionSelection||draft.point!==reviewCustom)return@setPositiveButton
                    productionContextWork(row,"Save known-good location",{productionContextStore.addReviewedSelection(primary,aliases,raw,corrected,lat,lon,productionRequestId,source)}){id->
                        productionFinish("database_recheck","Reviewed selection saved; reload and reverify ticket",correctedAddress=if(corrected)primary else null,selectionId=id)
                    }
                }.setNegativeButton("Back"){_,_->back()},back)
        }
    }
