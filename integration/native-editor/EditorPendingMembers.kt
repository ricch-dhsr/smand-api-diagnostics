    // A browse/filter dialog is not an edit. Track only forms, confirmations, external
    // editor pickers/documents, and actual draft/merge state.
    private var editorPendingDialog:android.app.Dialog?=null
    private var editorExternalRequest:Int?=null
    private fun editorTrackPendingDialog(dialog:android.app.Dialog){
        editorPendingDialog=dialog
        dialog.setOnDismissListener{if(editorPendingDialog===dialog)editorPendingDialog=null}
    }
    private fun editorHasPendingEdit():Boolean =
        editorPendingDialog?.isShowing==true||editorPickerToken!=null||editorExternalRequest!=null||
        (editorMapActive&&(reviewCustom!=null||reviewMergePair!=null||editorMergeCommit!=null||
            editorMergeTarget!=null||editorSplit!=null||editorAssociation!=null||editorMapFirst||
            (editorEntry==null&&editorCandidate==null&&(editorDraft.isNotBlank()||editorNewReturn!=null))))
    private fun editorResumeForHandoff(){
        if(productionFinished||isDestroyed||isFinishing||editorBusy)return
        if(editorPickerToken!=null||editorExternalRequest!=null){
            Toast.makeText(this,"Finish or cancel the open map or file picker, then return to the editor.",Toast.LENGTH_LONG).show()
            return
        }
        val row=editorRow
        if(editorPendingDialog?.isShowing!=true&&editorMapActive&&row!=null){
            editorShow(row,reviewCustom,false)
        }else editorForeground()
    }
    private fun editorLaunchDocument(request:Intent,code:Int){
        if(productionFinished||isFinishing||isDestroyed)return
        editorExternalRequest=code
        try{startActivityForResult(request,code)}
        catch(e:Exception){editorExternalRequest=null;editorAlert("File picker unavailable: "+e.message)}
    }
