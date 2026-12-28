"""15.6.47: menu presentation and navigation only, on exact 15.6.46 source."""
from pathlib import Path
root=Path("source/osmand-api-demo-master/OsmAnd-api-sample/app")
p=root/"src/main/java/net/osmand/osmandapidemo/MainActivity.kt"
s=p.read_text()
original=s
def rep(old,new):
    global s
    assert s.count(old)==1,(old[:120],s.count(old))
    s=s.replace(old,new,1)
def function(name,next_name,contents):
    global s
    a=s.index("    private fun "+name+"(")
    b=s.index("    private fun "+next_name+"(",a)
    s=s[:a]+contents.rstrip()+"\n"+s[b:]
def read(name):return Path("integration/native-editor/"+name).read_text()

# Record menus and aliases: keep all actual mutation calls, only change presentation/order.
rep('''        productionContextMenu(row,"Manage known-good location #${e.id}",
            "${e.address}\\n${e.lat}, ${e.lon}\\n\\nCurrent ticket: $ticket",items,back)''','''        // 15.6.26 order; direct shortcuts retained below the original eight.
        val orderedLabels=listOf("Merge another location into this one","Delete this location","Relocate to saved selection",
            if(ticket!=e.address && ticket !in e.aliases)"Add current address as alias" else "Current ticket address already belongs to this location — reverify",
            "Location details / aliases","View on map","Undo latest merge","Move to new location")
        val ordered=orderedLabels.map{label->items.single{it.first==label}}
        val shortcuts=items.filter{it.first !in orderedLabels}
        productionContextMenu(row,"Known good ${e.address}",
            "ID #${e.id}\\n${e.lat}, ${e.lon}\\n\\nCurrent ticket: $ticket",ordered,back,shortcuts)''')
rep('''items:List<Pair<String,()->Unit>>,back:()->Unit){
        if(!productionContextActive(row))return
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(20,12,20,12)}
        if(message.isNotBlank())panel.addView(android.widget.TextView(this).apply{text=message;textSize=16f;setPadding(4,4,4,16)})
        items.forEach{(label,action)->
            panel.addView(android.widget.Button(this).apply{text=label;setAllCaps(false);setOnClickListener{
                productionContextCloseDialog()
                if(productionContextActive(row))action()
            }})
        }''','''items:List<Pair<String,()->Unit>>,back:()->Unit,shortcuts:List<Pair<String,()->Unit>> = emptyList()){
        if(!productionContextActive(row))return
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(12),editorDp(8),editorDp(12),editorDp(8))}
        if(message.isNotBlank())panel.addView(android.widget.TextView(this).apply{text=message;textSize=16f;setPadding(editorDp(8),0,editorDp(8),editorDp(10))})
        fun addRows(rows:List<Pair<String,()->Unit>>){
            rows.forEach{(label,action)->
                panel.addView(productionMenuRow(label){
                    productionContextCloseDialog()
                    if(productionContextActive(row))action()
                })
            }
        }
        addRows(items)
        if(shortcuts.isNotEmpty()){
            panel.addView(productionMenuHeading("Additional shortcuts"))
            addRows(shortcuts)
        }''')
rep("    private fun productionContextReturn(row:",read("MenuRestoreHelpers.kt")+"\n    private fun productionContextReturn(row:")
# Context details, readable history, and dedicated aliases with proper parent.
function("productionContextDetails","productionContextMerge",read("MenuRestoreKnown.kt"))
# Picker cancellation returns to saved record or exact originating alias list.
rep("""val saved:org.json.JSONObject?,val fromMap:Boolean)
    private data class ContextPreview""","""val saved:org.json.JSONObject?,val fromMap:Boolean,val returnTo:(()->Unit)?=null)
    private data class ContextPreview""")
rep("private fun productionContextPick(row:org.json.JSONObject,e:NativeEditorStore.Entry,alias:String?,fromMap:Boolean){","private fun productionContextPick(row:org.json.JSONObject,e:NativeEditorStore.Entry,alias:String?,fromMap:Boolean,returnTo:(()->Unit)?=null){")
rep("ContextPicker(e,alias,reviewCustom,fromMap)","ContextPicker(e,alias,reviewCustom,fromMap,returnTo)")
rep("if(productionContextActive(row)){productionForeground();productionContextManage(row,p.entry,p.fromMap)}","if(productionContextActive(row)){productionForeground();p.returnTo?.invoke()?:productionContextManage(row,p.entry,p.fromMap)}")
rep("productionForeground();productionContextManage(row,p.entry,p.fromMap)\n        }","productionForeground();p.returnTo?.invoke()?:productionContextManage(row,p.entry,p.fromMap)\n        }")
# List helper: filter + top position saved by stable per-session keys, commands independent of filter.
function("productionBrowseList","productionBrowseMessage",read("MenuRestoreList.kt"))
rep('description="Nearby to original ticket evidence or the pending selection. Filter by address or alias.")','description="Nearby to original ticket evidence or the pending selection. Filter by address or alias.",stateKey="nearby-ticket")')
rep("private fun productionBrowseKnownList(row:org.json.JSONObject,fromMap:Boolean,all:Boolean,ids:Set<Long>?=null){","private fun productionBrowseKnownList(row:org.json.JSONObject,fromMap:Boolean,all:Boolean,ids:Set<Long>?=null,returnTo:(()->Unit)?=null){")
rep('productionBrowseKnownReturn={productionBrowseKnownList(row,fromMap,all,ids)};productionKnownDetails(row,p,fromMap)','productionBrowseKnownReturn={productionBrowseKnownList(row,fromMap,all,ids,returnTo)};productionKnownDetails(row,p,fromMap)')
rep('''{productionBrowseBack(row,fromMap)},description=if(!all&&ids==null)"40 nearest verified records to the current map center. Select a location for aliases, details and management." else "")''','''returnTo?:{productionBrowseBack(row,fromMap)},description=if(!all&&ids==null)"40 nearest verified records to the current map center. Select a location for aliases, details and management." else "",
            stateKey=when{ids!=null->"stack:"+ids.sorted().joinToString(",");returnTo!=null->"draft-known";all->"known-search";else->"known-center"})''')
rep("productionBrowseRemoveProvider();productionBrowseKnownReturn=null;productionContextCloseDialog();","productionBrowseRemoveProvider();productionBrowseKnownReturn=null;productionMenuPositions.clear();productionContextCloseDialog();")
# Draft summary separated from saved-record alias manager and map-first input.
rep("private fun productionSelectionEditor(row:org.json.JSONObject,selected:org.json.JSONObject,fromMap:Boolean){","private fun productionSelectionEditor(row:org.json.JSONObject,selected:org.json.JSONObject,fromMap:Boolean,initialText:String?=null){")
rep('setText(prior?.primary.orEmpty())','setText(initialText?:prior?.primary.orEmpty())')
rep('''        val back={productionSelectionBack(row,fromMap)}
        val b=android.app.AlertDialog.Builder(this).setTitle("Address near selected point — edit before saving").setView(panel).setNegativeButton("Back"){_,_->back()}.setPositiveButton("Use entered address",null)''','''        val back={if(prior!=null&&prior===productionSelection)productionSelectionAliases(row,prior,fromMap)else productionSelectionBack(row,fromMap)}
        val b=android.app.AlertDialog.Builder(this).setTitle("Address near selected point — edit before saving").setView(panel).setNegativeButton("Back"){_,_->back()}.setPositiveButton("Use entered address",null)
            .setNeutralButton("Existing known-good",null)''')
rep('var suggestions=emptyList<NativeEditorStore.Suggestion>();var gen=0;var filling=false','var suggestions=emptyList<NativeEditorStore.Suggestion>();var gen=0;var filling=false;var chosenKnown:Long?=null')
# Identical search loop also exists in standalone editor; narrow to pending draft.
a=s.index("    private fun productionSelectionEditor(");b=s.index("    private fun productionSelectionInput(",a)
frag=s[a:b]
needle="            if(filling)return\n            val q=input.text.toString().trim();val g=++gen;val reverse=q.length<2"
assert frag.count(needle)==1
s=s[:a]+frag.replace(needle,needle.replace("if(filling)return","if(filling)return\n            chosenKnown=null"))+s[b:]
rep('''            filling=true;gen++;input.setText(p.address);input.setSelection(input.text.length);filling=false;count.text="Edit the suggested address, then choose Use entered address."
        }
        dialog.getButton(-1).setOnClickListener{''','''            filling=true;gen++;input.setText(p.address);input.setSelection(input.text.length);filling=false
            chosenKnown=if(p.id<0)-p.id else null
            count.text=if(chosenKnown!=null)"Existing verified location — open it with Existing known-good, or edit text." else "Edit the suggested address, then choose Use entered address."
        }
        dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener{
            if(!productionContextAvailable(row)||selected!==reviewCustom)return@setOnClickListener
            val resume={productionSelectionEditor(row,selected,fromMap,input.text.toString())}
            val known=chosenKnown?.let{id->productionKnownPoints?.firstOrNull{it.id==id}}
            productionContextCloseDialog()
            if(known!=null){productionBrowseKnownReturn=resume;productionKnownDetails(row,known,fromMap)}
            else productionBrowseKnownList(row,fromMap,true,returnTo=resume)
        }
        dialog.getButton(-1).setOnClickListener{''')
function("productionSelectionAliases","productionSelectionSave",read("MenuRestoreDraft.kt"))
# Keep exact photo viewer, only provide guarded callback to originating draft.
rep("private fun productionViewTicket(row:org.json.JSONObject,fromMap:Boolean,editAddress:Boolean=false) {","private fun productionViewTicket(row:org.json.JSONObject,fromMap:Boolean,editAddress:Boolean=false,returnTo:(()->Unit)?=null) {")
rep('val uri=productionTicket ?: return\n        productionForeground()','val uri=productionTicket ?: run{returnTo?.invoke();return}\n        productionForeground()')
rep('''if(bitmap==null) { Toast.makeText(this,"Original ticket unavailable",Toast.LENGTH_LONG).show(); if(fromMap) reviewMap(row,reviewCustom,false); return@runOnUiThread }''','''if(bitmap==null) { Toast.makeText(this,"Original ticket unavailable",Toast.LENGTH_LONG).show(); if(returnTo!=null)returnTo() else if(fromMap) reviewMap(row,reviewCustom,false); return@runOnUiThread }''')
rep("productionTicketAndAddress(row,fromMap,bitmap,editAddress)","productionTicketAndAddress(row,fromMap,bitmap,editAddress,returnTo)")
rep("if(!productionFinished && fromMap) reviewMap(row,reviewCustom,false) }","if(!productionFinished){if(returnTo!=null)returnTo() else if(fromMap)reviewMap(row,reviewCustom,false)} }")
rep("private fun productionTicketAndAddress(row:org.json.JSONObject,fromMap:Boolean,bitmap:android.graphics.Bitmap,editAddress:Boolean) {","private fun productionTicketAndAddress(row:org.json.JSONObject,fromMap:Boolean,bitmap:android.graphics.Bitmap,editAddress:Boolean,returnTo:(()->Unit)?=null) {")
rep("if(!productionFinished && !isFinishing && !isDestroyed && fromMap) reviewMap(row,reviewCustom,false)","if(!productionFinished && !isFinishing && !isDestroyed){if(returnTo!=null)returnTo() else if(fromMap)reviewMap(row,reviewCustom,false)}")
# Only catch within photo function, not similarly worded unrelated locations.
a=s.index("    private fun productionTicketAndAddress(");b=s.index("    private class ProductionTicketPhoto",a)
photo=s[a:b]
assert photo.count("if(!productionFinished && fromMap) reviewMap(row,reviewCustom,false)")==1
s=s[:a]+photo.replace("if(!productionFinished && fromMap) reviewMap(row,reviewCustom,false)","if(!productionFinished && !isFinishing && !isDestroyed){if(returnTo!=null)returnTo() else if(fromMap)reviewMap(row,reviewCustom,false)}")+s[b:]
# Restore direct management label and explicit draft save label, keep all previous controls.
rep('control("Approve coordinates — return to Tasker"){productionApprove(row)}.setBackgroundColor(0xff28794b.toInt())','control(if(draft!=null)"Review & save new known-good location" else "Approve coordinates — return to Tasker"){productionApprove(row)}.setBackgroundColor(0xff28794b.toInt())')
rep('''            control("Nearby known-good locations"){productionKnownNearbyDialog(row,fromMap)}''','''            if(productionCanEditDatabase)control("Manage known-good locations"){productionKnownNearbyDialog(row,fromMap)}
            control("Nearby known-good locations"){productionKnownNearbyDialog(row,fromMap)}''')
# Standalone aliases already had filter/scroll; keep all operations, present separate primary and command rows.
# Standalone history gains readable summaries without losing full JSON.
rep('''val choices=editorStore.historyFor(e.id).map{raw->NativeEditorStore.Choice(editorHistoryLabel(raw),raw){editorAlert(runCatching{org.json.JSONObject(raw).toString(2)}.getOrDefault(raw))}}''','''val choices=editorStore.historyFor(e.id).map{raw->NativeEditorStore.Choice(editorHistoryLabel(raw),raw){editorAlert(productionReadableHistory(raw)+"\\n\\nFull evidence:\\n"+runCatching{org.json.JSONObject(raw).toString(2)}.getOrDefault(raw))}}''')
rep('''val choices=editorStore.history().map{raw->NativeEditorStore.Choice(editorHistoryLabel(raw),raw){editorAlert(runCatching{org.json.JSONObject(raw).toString(2)}.getOrDefault(raw))}}''','''val choices=editorStore.history().map{raw->NativeEditorStore.Choice(editorHistoryLabel(raw),raw){editorAlert(productionReadableHistory(raw)+"\\n\\nFull evidence:\\n"+runCatching{org.json.JSONObject(raw).toString(2)}.getOrDefault(raw))}}''')

# Version and regression assertions: immutable stores and bridge paths, exact preserved command set.
assert s.count("15.6.46")==2
s=s.replace("15.6.46","15.6.47")
g=root/"build.gradle";gradle=g.read_text();assert gradle.count('versionName "15.6.46"')==1
g.write_text(gradle.replace('versionName "15.6.46"','versionName "15.6.47"'))
def block(txt,start,end):return txt[txt.index(start):txt.index(end,txt.index(start))]
for start,end in [
 ("    private fun productionSelectionSave(","    private fun productionControls("),
 ("    private fun productionContextWrite(","    private fun productionContextConfirm("),
 ("    private fun productionApprove(","    internal fun productionFinish("),
 ("    private fun editorHome(","    private fun editorChoice("),
 ("    private fun editorControls(","    private fun editorVisibility("),
 ("    private fun productionBrowseRangeMenu(","    private fun productionBrowseLoadArea(")]:
    assert block(s,start,end)==block(original,start,end),(start,"must be unchanged")
controls=block(s,"    private fun productionControls(","    private fun productionDetails(")
for label in ("View Ticket","Correct address and reverify","Fit markers","Nearby MassGIS addresses","MassGIS near map center / range","Select MassGIS candidate","Nearby known-good locations","Select known good near map center","Search known-good / aliases","Select provider location","Custom location / map","Paste coordinates","Search MassGIS addresses","Offline OsmAnd address search","Details / Location View","Provider distances / diagnostics","Provider marker visibility","Stacking: ON","Map options","Open known-good database editor","Approve coordinates — return to Tasker","Cancel review — return to Tasker","Edit selection","Edit primary / aliases","Manage known-good locations","Review & save new known-good location"):
    assert label in controls,label
p.write_text(s)
print("15.6.47: original saved menu order; distinct selection draft; aliases/search parent navigation; photo returns to draft; existing record shortcut; unchanged live write/recheck and standalone maintenance controls")
