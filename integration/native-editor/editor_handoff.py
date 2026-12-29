from pathlib import Path
import sys, re
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path('source/osmand-api-demo-master')
base=root/'OsmAnd-api-sample/app/src/main/java/net/osmand/osmandapidemo'
p=base/'MainActivity.kt'
g=root/'OsmAnd-api-sample/app/build.gradle'
here=Path(__file__).parent
old=p.read_text()
s=old
def rep(a,b):
 global s
 assert s.count(a)==1,(a[:120],s.count(a))
 s=s.replace(a,b,1)
rep('        private var activeOfficeEditor:java.lang.ref.WeakReference<MainActivity>?=null','''        private var activeOfficeEditor:java.lang.ref.WeakReference<MainActivity>?=null
        // Keep a closing Activity until all queued SQLite work has actually drained.
        private var retiringOfficeEditor:MainActivity?=null
        private fun retiringEditor():MainActivity? {
            val e=retiringOfficeEditor?:return null
            if(e.editorWorker.isTerminated){retiringOfficeEditor=null;return null}
            return e
        }''')
start=s.index('            val openEditor=activeOfficeEditor?.get()',s.index('    private fun productionStart('))
end=s.index('            require(callingPackage',start)
s=s[:start]+s[end:]
rep('            require(state == null) { "Review interrupted; start a fresh request" }','''            require(state == null) { "Review interrupted; start a fresh request" }
            val prior=activeOfficeReview?.get()
            require(prior==null||prior===this||prior.productionFinished||prior.isDestroyed||prior.isFinishing){"Another route verification is already active; finish or cancel it first."}
            val openEditor=activeOfficeEditor?.get()?.takeIf{!it.productionFinished&&!it.isDestroyed&&!it.isFinishing}?:retiringEditor()
            require(openEditor==null||(!productionHistorical&&!openEditor.editorLinked)){"Finish the active linked editor or historical session before starting another verification."}''')
rep('''            if(!productionHistorical)activeOfficeReview=java.lang.ref.WeakReference(this)
            productionKnownRead()
            productionBrowsePrefetch(row)
            reviewActive=row
            reviewRows=org.json.JSONArray().put(row)
            productionPanel(row)
            productionHandler.postDelayed(productionTimeout,900000L)
            if(productionHistorical)productionBeginMapWait(row,true,false,"cold_or_warm_start")
            else productionShowReason(row,false,true)''','''            productionKnownRead()
            if(!productionHistorical)activeOfficeReview=java.lang.ref.WeakReference(this)
            productionHandler.postDelayed(productionTimeout,900000L)
            if(openEditor!=null){
                routeDiag("office verifier handoff editor busy="+openEditor.editorBusy+" pending="+openEditor.editorHasPendingEdit()+" changed="+openEditor.editorLinkedChanged)
                openEditor.reviewCloseOverlay()
                productionHandoff=OfficeHandoff(openEditor)
                productionAdvanceHandoff()
            }else productionContinueStart(row)''')
rep('    private fun productionPanel(row:org.json.JSONObject) {',here.joinpath('EditorHandoffMembers.kt').read_text()+'\n    private fun productionPanel(row:org.json.JSONObject) {')
rep('''        if(!productionMode||productionHistorical||productionFinished||isFinishing||isDestroyed||row!==productionRow||productionEditorToken!=null||productionReasonDialog!=null)return''','''        if(productionHandoff!=null||!productionMode||productionHistorical||productionFinished||isFinishing||isDestroyed||row!==productionRow||productionEditorToken!=null||productionReasonDialog!=null)return''')
rep('''        if(!productionMode||productionFinished||isFinishing||isDestroyed||row!==productionRow||productionEditorToken!=null||productionReasonDialog!=null||productionContextBusy||productionContextPicker!=null||productionContextDialog!=null)return''','''        if(productionHandoff!=null||!productionMode||productionFinished||isFinishing||isDestroyed||row!==productionRow||productionEditorToken!=null||productionReasonDialog!=null||productionContextBusy||productionContextPicker!=null||productionContextDialog!=null)return''')
rep('''        if(productionFinished || row!==productionRow || productionContextBusy || productionContextPreview!=null || productionContextPicker!=null || productionContextDialog!=null) return''','''        if(productionHandoff!=null || productionFinished || row!==productionRow || productionContextBusy || productionContextPreview!=null || productionContextPicker!=null || productionContextDialog!=null) return''')
rep('''        productionSelection=null;productionSelectionAdjusting=false
        productionBrowseRemoveProvider();''','''        productionHandoff=null
        productionHandler.removeCallbacks(productionHandoffTick)
        productionSelection=null;productionSelectionAdjusting=false
        productionBrowseRemoveProvider();''')
rep('''        activeOfficeReview?.get()===this && productionTicket!=null && productionEditorToken==null && !productionEditorTransition''','''        activeOfficeReview?.get()===this && productionTicket!=null && productionEditorToken==null && !productionEditorTransition && productionHandoff==null''')
rep('''    private val editorWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun editorDp''','''    private val editorWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
'''+here.joinpath('EditorPendingMembers.kt').read_text()+'''    private fun editorDp''')
rep('''    private fun editorForeground(){reviewCloseOverlay();startActivity(Intent(this,javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))}''','''    private fun editorForeground(){if(productionFinished||isFinishing||isDestroyed)return;reviewCloseOverlay();startActivity(Intent(this,javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))}''')
rep('''        android.app.AlertDialog.Builder(this).setTitle(title+" — "+editorModeName).setMessage(msg).setNegativeButton("Cancel"){_,_->back()}
            .setOnCancelListener{back()}.setPositiveButton("Confirm"){_,_->editorDialogReturn={editorDialogReturn=parent;editorConfirm(title,msg,action)};action()}.show()''','''        val dialog=android.app.AlertDialog.Builder(this).setTitle(title+" — "+editorModeName).setMessage(msg).setNegativeButton("Cancel"){_,_->back()}
            .setOnCancelListener{back()}.setPositiveButton("Confirm"){_,_->if(!productionFinished){editorDialogReturn={editorDialogReturn=parent;editorConfirm(title,msg,action)};action()}}.create()
        editorTrackPendingDialog(dialog);dialog.show()''')
rep('''        dialog.show();dialog.getButton(-1).setOnClickListener{
            val t=input.text.toString().trim();if(t.isBlank()){input.error="Enter a value";return@setOnClickListener}''','''        editorTrackPendingDialog(dialog);dialog.show();dialog.getButton(-1).setOnClickListener{
            if(productionFinished)return@setOnClickListener
            val t=input.text.toString().trim();if(t.isBlank()){input.error="Enter a value";return@setOnClickListener}''')
rep('''    private fun editorAction(action:()->Long,after:(Long)->Unit){
        if(editorBusy)return''','''    private fun editorAction(action:()->Long,after:(Long)->Unit){
        if(editorBusy||productionFinished||isFinishing||isDestroyed)return''')
rep('''            runOnUiThread{if(isDestroyed)return@runOnUiThread;wait.dismiss();editorBusy=false
                result.fold''','''            runOnUiThread{if(isDestroyed||productionFinished||isFinishing)return@runOnUiThread;wait.dismiss();editorBusy=false
                result.fold''')
rep('''    private fun editorShow(row:org.json.JSONObject,selected:org.json.JSONObject?=null,fit:Boolean=true,focusSelected:Boolean=false){
        editorDialogReturn''','''    private fun editorShow(row:org.json.JSONObject,selected:org.json.JSONObject?=null,fit:Boolean=true,focusSelected:Boolean=false){
        if(productionFinished||isFinishing||isDestroyed)return
        editorDialogReturn''')
rep('''                if(g!=gen||!dialog.isShowing)return@postDelayed''','''                if(g!=gen||!dialog.isShowing||productionFinished||isFinishing||isDestroyed)return@postDelayed''')
rep('''                    runOnUiThread{if(g!=gen||!dialog.isShowing||isDestroyed)return@runOnUiThread''','''                    runOnUiThread{if(g!=gen||!dialog.isShowing||isDestroyed||productionFinished||isFinishing)return@runOnUiThread''')
rep('''        dialog.show();dialog.getButton(-1).setOnClickListener{val a=input.text.toString().trim();if(a.isBlank()){input.error="Enter an address";return@setOnClickListener};dialog.dismiss();use(a,chosen?.takeIf{it.address==a})};refresh()''','''        editorTrackPendingDialog(dialog);dialog.show();dialog.getButton(-1).setOnClickListener{if(productionFinished)return@setOnClickListener;val a=input.text.toString().trim();if(a.isBlank()){input.error="Enter an address";return@setOnClickListener};dialog.dismiss();use(a,chosen?.takeIf{it.address==a})};refresh()''')
# Track document pickers, not the independently tracked custom map picker.
lines=s.splitlines(keepends=True)
hits=0
for i,l in enumerate(lines):
 if 'startActivityForResult(Intent(Intent.ACTION_' in l and re.search(r',1591(?:1|3|5)\)',l):
  lines[i]=l.replace('startActivityForResult(Intent(Intent.ACTION_','editorLaunchDocument(Intent(Intent.ACTION_')
  hits+=1
assert hits==4,hits
s=''.join(lines)
rep('''                if(buttonId!=15790||isDestroyed||editorBusy||editorMergeCommit!=null)return@runOnUiThread''','''                if(buttonId!=15790||isDestroyed||isFinishing||productionFinished||editorBusy||editorMergeCommit!=null)return@runOnUiThread''')
rep('''    private fun editorRange(row:org.json.JSONObject){
        if(editorBusy)return''','''    private fun editorRange(row:org.json.JSONObject){
        if(editorBusy||productionFinished||isFinishing||isDestroyed)return''')
rep('''                if(isDestroyed||editorRow!==row||!editorMapActive)return@runOnUiThread''','''                if(isDestroyed||isFinishing||productionFinished||editorRow!==row||!editorMapActive)return@runOnUiThread''')
rep('''    private fun editorActivityResult(request:Int,result:Int,data:Intent?){
        if(request==15912)''','''    private fun editorActivityResult(request:Int,result:Int,data:Intent?){
        if(editorExternalRequest==request)editorExternalRequest=null
        if(productionFinished||isDestroyed||isFinishing)return
        if(request==15912)''')
rep('''    fun editorCleanup(){if(!editorMode||productionFinished)return;if(activeOfficeEditor?.get()===this)activeOfficeEditor=null;productionFinished=true;productionHandler.removeCallbacksAndMessages(null);productionKnownRemove();editorRemoveContextButtons();reviewCloseOverlay();try{mAidlHelper?.removeMapLayer(reviewLayer);mAidlHelper?.removeMapLayer(reviewSelectedLayer);mAidlHelper?.refreshMap()}catch(_:Exception){};editorWorker.shutdown()}''','''    fun editorCleanup(){
        if(!editorMode||productionFinished)return
        productionFinished=true
        val owned=activeOfficeEditor?.get()===this
        if(owned)activeOfficeEditor=null
        val pending=editorPendingDialog;editorPendingDialog=null
        runCatching{pending?.dismiss()}
        if(editorPickerToken!=null)runCatching{finishActivity(15912)}
        editorPickerToken=null
        editorExternalRequest?.let{code->runCatching{finishActivity(code)}}
        editorExternalRequest=null
        productionHandler.removeCallbacksAndMessages(null)
        productionKnownRemove();editorRemoveContextButtons();reviewCloseOverlay()
        try{mAidlHelper?.removeMapLayer(reviewLayer);mAidlHelper?.removeMapLayer(reviewSelectedLayer);mAidlHelper?.refreshMap()}catch(_:Exception){}
        editorWorker.shutdown()
        if(owned&&!editorWorker.isTerminated){
            retiringOfficeEditor=this
            val release=object:Runnable{override fun run(){
                if(retiringOfficeEditor!==this@MainActivity)return
                if(editorWorker.isTerminated)retiringOfficeEditor=null
                else android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this,250L)
            }}
            android.os.Handler(android.os.Looper.getMainLooper()).post(release)
        }
    }''')
rep('''    private fun editorFinishClose(){
        if(productionFinished)return''','''    private fun editorFinishClose(){
        if(productionFinished||editorBusy)return''')
rep('''    private fun editorRefreshMapNow(){
        if(editorBusy||editorMergeCommit!=null)return''','''    private fun editorRefreshMapNow(){
        if(editorBusy||editorMergeCommit!=null||productionFinished||isFinishing||isDestroyed)return''')
rep('''                        runOnUiThread{editorBusy=false;if(!isDestroyed&&!isFinishing&&editorRow===r){''','''                        runOnUiThread{editorBusy=false;if(!isDestroyed&&!isFinishing&&!productionFinished&&editorRow===r){''')
rep('''    private fun editorBackupRun(action:()->String){
        if(editorBusy)return''','''    private fun editorBackupRun(action:()->String){
        if(editorBusy||productionFinished||isFinishing||isDestroyed)return''')
rep('''runOnUiThread{if(isDestroyed)return@runOnUiThread;wait.dismiss();editorBusy=false;editorAlert(result.getOrElse{it.message?:"Backup verification failed"})}''','''runOnUiThread{if(isDestroyed||productionFinished||isFinishing)return@runOnUiThread;wait.dismiss();editorBusy=false;editorAlert(result.getOrElse{it.message?:"Backup verification failed"})}''')
rep('''    private fun productionOpenEditor(target:Long=0L){
        if(productionContextBusy''','''    private fun productionOpenEditor(target:Long=0L){
        if(productionHandoff!=null){productionForeground();productionAdvanceHandoff();return}
        if(productionContextBusy''')
rep('''            if(active.productionEditorTransition){Toast.makeText(this,"Returning to verification",Toast.LENGTH_SHORT).show();return}''','''            if(active.productionHandoff!=null){active.productionForeground();active.productionAdvanceHandoff();return}
            if(active.productionEditorTransition){Toast.makeText(this,"Returning to verification",Toast.LENGTH_SHORT).show();return}''')
rep('''        if(active!=null&&!active.productionFinished&&!active.isDestroyed){
            if(backups)''','''        if(active!=null&&!active.productionFinished&&!active.isDestroyed&&!active.isFinishing){
            if(active.productionHandoff!=null){resumeActiveVerification();return}
            if(backups)''')
rep('''        if(current!=null&&!current.isDestroyed&&!current.isFinishing&&!current.productionFinished){
            current.editorForeground()
            if(!current.editorBusy){if(backups)current.editorBackupMenu()else current.editorHome()}
            return
        }
        startActivity(Intent(this,ProductionKnownGoodEditorActivity::class.java)''','''        if(current!=null&&!current.isDestroyed&&!current.isFinishing&&!current.productionFinished){
            if(current.editorHasPendingEdit()){current.editorResumeForHandoff();return}
            current.editorForeground()
            if(!current.editorBusy){if(backups)current.editorBackupMenu()else current.editorHome()}
            return
        }
        if(retiringEditor()!=null){Toast.makeText(this,"Previous database editor is finishing; please wait.",Toast.LENGTH_SHORT).show();return}
        startActivity(Intent(this,ProductionKnownGoodEditorActivity::class.java)''')
rep('''                val other=activeOfficeEditor?.get()
                if(other!=null&&other!==this&&!other.isDestroyed&&!other.isFinishing&&!other.productionFinished){
                    setResult(RESULT_CANCELED);finish()
                }else{activeOfficeEditor=java.lang.ref.WeakReference(this);editorHome()}''','''                val other=activeOfficeEditor?.get()
                val review=activeOfficeReview?.get()?.takeIf{!it.productionFinished&&!it.isDestroyed&&!it.isFinishing}
                val conflictsWithReview=review!=null&&(review.productionHandoff!=null||!editorLinked||review.productionEditorToken!=editorReviewToken)
                if(conflictsWithReview||retiringEditor()!=null||(other!=null&&other!==this&&!other.isDestroyed&&!other.isFinishing&&!other.productionFinished)){
                    setResult(RESULT_CANCELED);finish()
                }else{activeOfficeEditor=java.lang.ref.WeakReference(this);editorHome()}''')
assert s.count('15.6.47')==2
s=s.replace('15.6.47','15.6.48')
# No coordinate approval, contextual editor, saved-record commands or store changes.
def cut(x,a,b):
 return x[x.index(a):x.index(b)]
for a,b in [('    private fun productionSelectionSave(', '    private fun productionControls('),
 ('    private fun productionControls(', '    private fun productionApprove('),
 ('    internal fun productionFinish(', '    internal fun productionCleanup('),
 ('    private fun editorSave(', '    private fun editorInstallCallback('),
 ('    private fun editorConfirmMerge(', '    private fun editorVisibility('),
 ('    private fun productionAcceptEditorReturn(', '    private fun productionEditorReturned(')]:
 assert cut(s,a,b)==cut(old,a,b),(a,b)
# The ordinary editor's menu labels are untouched (only document launching is routed through tracked helper).
q=cut(old,'    private fun editorHome(', '    private fun editorChoice(')
r=cut(s,'    private fun editorHome(', '    private fun editorChoice(')
assert q.replace('startActivityForResult(Intent(Intent.ACTION_','editorLaunchDocument(Intent(Intent.ACTION_')==r
assert 'Close the existing database editor (save or discard pending changes) before starting route verification.' not in s
assert s.index('require(callingPackage',s.index('private fun productionStart'))<s.index('openEditor.reviewCloseOverlay()')
assert s.count('productionHandler.postDelayed(productionTimeout,900000L)')==1
assert s.count('editorTrackPendingDialog(dialog)')==3
assert s.count('editorWorker.shutdown()')==1
# Regression tests expect v15.6.47 menu restoration before this patch. Version bump only.
gradle=g.read_text();assert gradle.count('versionName "15.6.47"')==1
g.write_text(gradle.replace('versionName "15.6.47"','versionName "15.6.48"'))
p.write_text(s)
(base/'EditorHandoffRules.java').write_text(here.joinpath('EditorHandoffRules.java').read_text())
print("15.6.48 handoff: validated caller before close, bounded wait, explicit discard, worker drain and recheck; unaffected menus/store/approval preserved")
