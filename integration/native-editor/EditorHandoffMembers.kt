    // The verifier owns this handoff until the old standalone editor has fully released
    // its worker. Never share a stale Tasker snapshot after a committed/uncertain write.
    private data class OfficeHandoff(val editor:MainActivity,var choice:Int=EditorHandoffRules.ASK,
        var changed:Boolean=false,var panel:String="")
    private var productionHandoff:OfficeHandoff?=null
    private val productionHandoffTick=Runnable{productionAdvanceHandoff()}
    private fun productionHandoffPanel(row:org.json.JSONObject,h:OfficeHandoff,state:String){
        if(h.panel==state)return
        h.panel=state
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(16),editorDp(16),editorDp(16),editorDp(16))}
        panel.addView(android.widget.TextView(this).apply{textSize=20f;text=row.getString("address")})
        panel.addView(android.widget.TextView(this).apply{
            textSize=16f
            text=when(state){
                "pending"->"The known-good editor has an unfinished edit. Finish and save it in the editor, or discard the unsaved edit. Previously saved changes stay saved."
                "operator"->"Waiting for you to finish or cancel the existing editor changes. Verification will continue when the editor is clear."
                "worker"->"Closing the known-good editor and waiting for its database work to finish…"
                else->"Waiting for the current database operation to finish…"
            }
        })
        fun button(label:String,action:()->Unit){panel.addView(android.widget.Button(this).apply{text=label;setOnClickListener{
            if(!productionFinished&&productionHandoff===h)action()
        }})}
        if(state=="pending"||state=="operator"){
            button("Finish / save in editor"){
                h.choice=EditorHandoffRules.FINISH_EDIT
                productionHandoffPanel(row,h,"operator")
                h.editor.editorResumeForHandoff()
            }
            button("Discard unsaved edit — continue"){
                h.choice=EditorHandoffRules.DISCARD
                productionAdvanceHandoff()
            }
        }
        button("Cancel verification"){productionFinish("cancelled","Cancelled while waiting for the database editor")}
        setContentView(android.widget.ScrollView(this).apply{addView(panel)})
    }
    private fun productionAdvanceHandoff(){
        val h=productionHandoff?:return
        val row=productionRow?:return
        if(productionFinished||isDestroyed||isFinishing)return
        val e=h.editor
        val closed=e.productionFinished||e.isFinishing||e.isDestroyed
        // A destroyed editor may not have delivered its write callback. Reload conservatively.
        h.changed=h.changed||e.editorLinkedChanged||(closed&&e.editorBusy)
        val step=EditorHandoffRules.next(closed,e.editorWorker.isTerminated,e.editorBusy,
            e.editorHasPendingEdit(),h.changed,h.choice)
        try{
            when(step){
                EditorHandoffRules.Step.WAIT_BUSY->productionHandoffPanel(row,h,"busy")
                EditorHandoffRules.Step.WAIT_WORKER->productionHandoffPanel(row,h,"worker")
                EditorHandoffRules.Step.ASK_OPERATOR->productionHandoffPanel(row,h,"pending")
                EditorHandoffRules.Step.WAIT_OPERATOR->productionHandoffPanel(row,h,"operator")
                EditorHandoffRules.Step.CLOSE_EDITOR->{
                    routeDiag("office handoff closing standalone editor discard="+(h.choice==EditorHandoffRules.DISCARD)+" changed="+h.changed)
                    e.editorFinishClose()
                    productionHandoffPanel(row,h,"worker")
                }
                EditorHandoffRules.Step.CONTINUE,EditorHandoffRules.Step.RECHECK->{
                    if(retiringOfficeEditor===e)retiringOfficeEditor=null
                    if(activeOfficeEditor?.get()===e)activeOfficeEditor=null
                    productionHandoff=null
                    productionHandler.removeCallbacks(productionHandoffTick)
                    routeDiag("office handoff complete changed="+h.changed)
                    productionForeground()
                    if(step==EditorHandoffRules.Step.RECHECK){
                        if(productionCanEditDatabase)productionFinish("database_recheck","Standalone editor closed; reload and reverify the ticket using the current database")
                        else productionFinish("error","Database changed; restart address verification with fresh database evidence")
                    }else productionContinueStart(row)
                    return
                }
            }
        }catch(t:Exception){
            routeDiag("office handoff failed "+t.javaClass.simpleName)
            productionFinish("error","Could not safely hand off the database editor: "+(t.message?:"unknown error"))
            return
        }
        productionHandler.removeCallbacks(productionHandoffTick)
        productionHandler.postDelayed(productionHandoffTick,250L)
    }
    private fun productionContinueStart(row:org.json.JSONObject){
        if(productionFinished||productionHandoff!=null||isFinishing||isDestroyed)return
        productionBrowsePrefetch(row)
        reviewActive=row
        reviewRows=org.json.JSONArray().put(row)
        productionPanel(row)
        if(productionHistorical)productionBeginMapWait(row,true,false,"cold_or_warm_start")
        else productionShowReason(row,false,true)
    }
