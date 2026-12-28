    private fun productionContextDetails(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean){
        if(!productionContextAvailable(row))return
        val back={productionContextManage(row,e,fromMap)}
        val reopen={productionContextDetails(row,e,fromMap)}
        val alt=e.aliases.filter{it!=e.address}
        val verified=if(e.by=="OriginalKnownGood")"Original known-good database" else e.by.ifBlank{"Not recorded"}
        productionContextMenu(row,"Location details",
            "Primary address:\n${e.address}\nID #${e.id}\n${e.lat}, ${e.lon}\n\nVerification: $verified\nVerified date: ${e.date.ifBlank{"Not recorded"}}\n\nAlternate aliases (${alt.size}):\n"+alt.ifEmpty{listOf("None")}.joinToString("\n"),
            listOf("View on map" to {productionContextView(row,e)},
                "History" to {productionContextHistory(row,e,fromMap)},
                "Manage aliases" to {productionContextAliases(row,e,fromMap,reopen)},
                "Location View" to {productionContextCloseDialog();productionLocationView(row,productionContextPoint(e),fromMap)}),back)
    }
    private fun productionContextHistory(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean){
        productionContextWork(row,"Location history",{productionContextStore.historyFor(e.id)}){history->
            val back={productionContextDetails(row,e,fromMap)}
            if(history.isEmpty()){productionBrowseMessage(row,"History #${e.id}","No recorded edits",back);return@productionContextWork}
            fun showList(){
                productionBrowseList(row,"History #${e.id}",history.map{raw->
                    val summary=productionReadableHistory(raw)
                    BrowseChoice(editorHistoryLabel(raw),summary+" "+raw){
                        val detailBack={showList()}
                        productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("Location edit history").setMessage(summary)
                            .setNeutralButton("Full evidence"){_,_->productionBrowseMessage(row,"Full edit evidence",runCatching{org.json.JSONObject(raw).toString(2)}.getOrDefault(raw),detailBack)}
                            .setPositiveButton("Back"){_,_->detailBack()},detailBack)
                    }
                },back,stateKey="history-${e.id}")
            }
            showList()
        }
    }
    private fun productionContextAliases(row:org.json.JSONObject,e:NativeEditorStore.Entry,fromMap:Boolean,parent:(()->Unit)?=null){
        if(!productionContextAvailable(row))return
        val back=parent?:{productionContextManage(row,e,fromMap)}
        val reopen={productionContextAliases(row,e,fromMap,back)}
        val commands=listOf(
            BrowseChoice("Add alias"){productionContextAliasInput(row,e,e.address,null,false,fromMap,reopen)},
            BrowseChoice("Rename primary (keep old as alias)"){productionContextAliasInput(row,e,e.address,null,true,fromMap,reopen)},
            BrowseChoice("Create new alias from this address"){productionContextAliasInput(row,e,e.address,null,false,fromMap,reopen)})
        val items=e.aliases.filter{it!=e.address}.map{alias->BrowseChoice(alias){productionContextAliasActions(row,e,alias,fromMap,reopen)}}
        productionBrowseList(row,"Aliases #${e.id}",items,back,hint="Filter alternate aliases",description="Primary address:\n${e.address}\n${e.lat}, ${e.lon}",
            stateKey="aliases-${e.id}",commands=commands,countLabel="alternate aliases")
    }
    private fun productionContextAliasActions(row:org.json.JSONObject,e:NativeEditorStore.Entry,alias:String,fromMap:Boolean,back:()->Unit){
        productionContextMenu(row,"Alias",alias+"\n\nPrimary: "+e.address+"\nLocation #${e.id}",listOf(
            "Create new alias from this address" to {productionContextAliasInput(row,e,alias,null,false,fromMap,back)},
            "Edit alias" to {productionContextAliasInput(row,e,alias,alias,false,fromMap,back)},
            "Make alias primary (keep old primary as alias)" to {productionContextConfirm(row,"Set primary address",
                "Make $alias the primary address of #${e.id}?\nThe old primary remains an alias; coordinates stay unchanged.",back){productionContextStore.promoteAlias(e,alias)}},
            "Remove alias" to {productionContextConfirm(row,"Remove alias","Remove $alias from location #${e.id}? The primary and coordinates stay unchanged.",back){productionContextStore.removeAlias(e,alias)}},
            "Move alias to new location" to {productionContextPick(row,e,alias,fromMap,back)}
        ),back)
    }
    private fun productionContextAliasInput(row:org.json.JSONObject,e:NativeEditorStore.Entry,base:String,old:String?,rename:Boolean,fromMap:Boolean,back:()->Unit){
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
