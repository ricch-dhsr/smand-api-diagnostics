    private fun productionSelectionAliases(row:org.json.JSONObject,draft:ReviewedSelection,fromMap:Boolean){
        if(!productionContextAvailable(row)||draft!==productionSelection||draft.point!==reviewCustom)return
        productionForeground()
        val back={productionSelectionBack(row,fromMap)}
        val reopen={productionSelectionAliases(row,draft,fromMap)}
        val raw=row.getString("address")
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(12),editorDp(8),editorDp(12),editorDp(8))}
        fun line(text:String,bold:Boolean=false){
            panel.addView(android.widget.TextView(this).apply{this.text=text;textSize=if(bold)17f else 14f;setPadding(editorDp(8),editorDp(4),editorDp(8),editorDp(4));if(bold)setTypeface(null,android.graphics.Typeface.BOLD)})
        }
        fun command(label:String,act:()->Unit){
            panel.addView(productionMenuRow(label){productionContextCloseDialog();if(productionContextAvailable(row)&&draft===productionSelection&&draft.point===reviewCustom)act()})
        }
        line("Pending red point • Unsaved")
        line(productionBrowseCoords(draft.point))
        panel.addView(productionMenuHeading("Proposed primary address"))
        line(draft.primary,true)
        command("Edit primary address / search nearby addresses"){productionSelectionEditor(row,draft.point,fromMap)}
        command("Rename primary (keep old as alias)"){productionSelectionInput(row,draft,fromMap,"Primary address",draft.primary){a->draft.aliases.add(draft.primary);draft.primary=a;draft.corrected=if(a==raw)false else null}}
        panel.addView(productionMenuHeading("Alternate aliases (${draft.aliases.size})"))
        command("Add alias"){productionSelectionInput(row,draft,fromMap,"New alias",draft.primary){draft.aliases.add(it)}}
        command("Create new alias from this address"){productionSelectionInput(row,draft,fromMap,"New alias",draft.primary){draft.aliases.add(it)}}
        for(a in draft.aliases.toList())command(a){
            productionContextMenu(row,"Alias",a+"\n\nProposed primary: "+draft.primary+"\nUnsaved — coordinates stay unchanged.",listOf(
                "Create new alias from this address" to {productionSelectionInput(row,draft,fromMap,"New alias",a){draft.aliases.add(it)}},
                "Edit alias" to {productionSelectionInput(row,draft,fromMap,"Edit alias",a){v->draft.aliases[draft.aliases.indexOf(a)]=v}},
                "Make alias primary (keep old primary as alias)" to {draft.aliases.remove(a);draft.aliases.add(draft.primary);draft.primary=a;draft.corrected=if(a==raw)false else null;reopen()},
                "Remove alias" to {draft.aliases.remove(a);reopen()}
            ),reopen)
        }
        panel.addView(productionMenuHeading("Original ticket address"))
        line(raw,true)
        command("View Ticket"){productionViewTicket(row,fromMap,returnTo=reopen)}
        if(draft.primary!=raw){
            line(when(draft.corrected){true->"Correct ticket to proposed primary • original text will be audit evidence";false->"Keep ticket address as alias (only if same delivery identity)";null->"Choose whether to keep or correct the ticket"})
            command("Ticket address — keep or correct"){
                productionContextMenu(row,"Ticket address","Original: "+raw+"\nProposed primary: "+draft.primary+"\nOnly retain a genuine alternate name. Correct incomplete or wrong addresses after inspecting the original photo.",listOf(
                    "Keep ticket address as alias" to {draft.corrected=false;reopen()},
                    "Correct ticket address to proposed primary" to {draft.corrected=true;draft.aliases.remove(raw);reopen()}
                ),reopen)
            }
        }
        panel.addView(productionMenuHeading("Existing verified location"))
        command("Use existing known-good instead"){productionBrowseKnownList(row,fromMap,true,returnTo=reopen)}
        productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("Edit selection — primary / aliases")
            .setView(android.widget.ScrollView(this).apply{addView(panel)})
            .setNegativeButton("Back"){_,_->back()}
            .setNeutralButton("Discard draft"){_,_->productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("Discard unsaved address edits?")
                .setMessage("The pending coordinates will remain selected. No database changes have been made.")
                .setNegativeButton("Keep editing"){_,_->reopen()}
                .setPositiveButton("Discard"){_,_->if(draft===productionSelection){productionSelection=null;back()}},reopen)}
            .setPositiveButton("Done — return to map"){_,_->back()},back)
    }
