"""Apply only after the complete 15.6.43 production workflow, with fail-closed anchors."""
from pathlib import Path
import hashlib
root=Path("source/osmand-api-demo-master/OsmAnd-api-sample/app")
p=root/"src/main/java/net/osmand/osmandapidemo/MainActivity.kt"
store=p.with_name("NativeEditorStore.kt")
before_store=hashlib.sha256(store.read_bytes()).hexdigest()
s=p.read_text()
def replace(old,new):
    global s
    assert s.count(old)==1, (old[:150],s.count(old))
    s=s.replace(old,new,1)
members=Path("integration/native-editor/ContextVerifierMembers.kt").read_text()
anchor="    private fun productionKnownDetails(row:org.json.JSONObject,p:KnownGoodReferenceSnapshot.Point,fromMap:Boolean) {"
replace(anchor,members+"\n"+anchor+"""
        if(productionCanEditDatabase) {
            productionContextOpen(row,p,fromMap)
            return
        }""")
replace('        if(productionCanEditDatabase)detailBuilder.setView(android.widget.Button(this).apply{this.text="Edit this known-good location";setOnClickListener{detailsDialog?.dismiss();productionOpenEditor(p.id)}})\n','')
replace('        var detailsDialog:android.app.AlertDialog?=null\n        detailsDialog=detailBuilder','        detailBuilder')
replace('    private fun productionControls(row:org.json.JSONObject, control:(String,()->Unit)->android.widget.TextView, fromMap:Boolean) {\n',
        '    private fun productionControls(row:org.json.JSONObject, control:(String,()->Unit)->android.widget.TextView, fromMap:Boolean) {\n        if(productionContextControls(row,control,fromMap))return\n')
replace('        if(productionMapStatus.isNotBlank()){\n            control("Retry / show map")',
        '        if(productionMapStatus.isNotBlank()&&!productionContextBusy&&productionContextPreview==null&&productionContextPicker==null){\n            control("Retry / show map")')
replace('    private fun productionKnownSync() {\n','    private fun productionKnownSync() {\n        if(productionContextPreview!=null||productionContextBusy)return\n')
replace('    private fun productionApprove(row:org.json.JSONObject) {\n        if(productionFinished || row!==productionRow) return',
        '    private fun productionApprove(row:org.json.JSONObject) {\n        if(productionFinished || row!==productionRow || productionContextBusy || productionContextPreview!=null || productionContextPicker!=null || productionContextDialog!=null) return')
replace('    internal fun productionCleanup() {\n','    internal fun productionCleanup() {\n        productionContextCloseDialog();productionContextPicker=null;productionContextPreview=null;reviewMergePair=null\n')
replace('    private fun productionOpenEditor(target:Long=0L){\n        if(!productionCanEditDatabase',
        '    private fun productionOpenEditor(target:Long=0L){\n        if(productionContextBusy||productionContextPreview!=null||productionContextPicker!=null||productionContextDialog!=null){Toast.makeText(this,"Finish contextual maintenance first",Toast.LENGTH_SHORT).show();return}\n        if(!productionCanEditDatabase')
replace('    private fun reviewPicker(row: org.json.JSONObject, target: org.json.JSONObject? = null) {\n',
        '    private fun reviewPicker(row: org.json.JSONObject, target: org.json.JSONObject? = null) {\n        if(productionMode&&(productionContextBusy||productionContextPreview!=null))return\n')
replace('            (target ?: reviewCustom)?.let { selected ->',
        '            (target ?: productionContextPicker?.let{productionContextPoint(it.entry)} ?: reviewCustom)?.let { selected ->')
replace('            intent.putExtra("address",target?.getString("label") ?: row.getString("address"))',
        '            intent.putExtra("address",target?.getString("label") ?: productionContextPicker?.let{it.alias?:it.entry.address} ?: row.getString("address"))')
replace('if(productionMode) { productionPickerToken=null; productionForeground(); productionPanel(row) } else if(target!=null)',
        'if(productionMode) { productionPickerToken=null; if(!productionContextPickerFailed(row)){productionForeground(); productionPanel(row)} } else if(target!=null)')
replace('            if(productionFinished || row!==productionRow) return\n            if(code==android.app.Activity.RESULT_OK',
        '            if(productionFinished || row!==productionRow) return\n            if(productionContextPickerReturned(row,code,data,token,lat,lon))return\n            if(code==android.app.Activity.RESULT_OK')
replace('    private fun productionKnownNearbyDialog(row:org.json.JSONObject,fromMap:Boolean) {\n',
        '    private fun productionKnownNearbyDialog(row:org.json.JSONObject,fromMap:Boolean) {\n        if(productionContextBusy||productionContextPreview!=null||productionContextPicker!=null)return\n')
replace('            active.productionRow?.let{active.productionForeground();active.productionBeginMapWait(it,false,false,"resume")}',
        '            if(active.productionContextBusy||active.productionContextPicker!=null||active.productionContextDialog!=null){active.productionForeground();return}\n            active.productionRow?.let{active.productionForeground();active.productionBeginMapWait(it,active.productionContextPreview!=null,false,"resume")}')
# Safety: map waits/launch cannot restore ordinary controls while a contextual dialog/operation is active.
replace('if(!productionMode||productionFinished||isFinishing||isDestroyed||row!==productionRow||productionEditorToken!=null||productionReasonDialog!=null)return\n        productionStopMapWait()',
        'if(!productionMode||productionFinished||isFinishing||isDestroyed||row!==productionRow||productionEditorToken!=null||productionReasonDialog!=null||productionContextBusy||productionContextPicker!=null||productionContextDialog!=null)return\n        productionStopMapWait()')
# No changes to the existing production writer, backup policy, or legacy methods.
assert s.count("15.6.43")==2
s=s.replace("15.6.43","15.6.44")
p.write_text(s)
g=root/"build.gradle"
gradle=g.read_text()
assert gradle.count('versionName "15.6.43"')==1
g.write_text(gradle.replace('versionName "15.6.43"','versionName "15.6.44"'))
assert hashlib.sha256(store.read_bytes()).hexdigest()==before_store
assert 'productionContextStore.aliasFromTicket(e,ticket)' in s
assert 'productionFinish("database_recheck","Known-good database changed;' in s
assert 'productionOpenEditor(p.id)' not in s
assert 'reviewManageConfirm(row,target,' in s
assert 'productionContextPickerReturned(row,code,data,token,lat,lon)' in s
for command in ('merge','delete','relocate','split','aliasFromTicket','promoteAlias','rename','removeAlias','alias','undoLatest','historyFor'):
    assert ('productionContextStore.'+command+'(') in members
print("15.6.44 contextual menu, guarded writer and map-preview hooks applied; writer unchanged")
