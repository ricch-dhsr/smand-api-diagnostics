    private fun productionBrowseList(row:org.json.JSONObject,title:String,items:List<BrowseChoice>,back:()->Unit,hint:String="Filter by address, lot, alias or ID",description:String="",stateKey:String=title,commands:List<BrowseChoice> = emptyList(),countLabel:String=""){
        if(!productionBrowseAvailable(row))return
        productionForeground()
        productionContextCloseDialog()
        val layout=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(12),editorDp(8),editorDp(12),editorDp(8))}
        val pos=productionMenuPositions[stateKey]
        if(description.isNotBlank())layout.addView(android.widget.TextView(this).apply{text=description;textSize=16f;setPadding(0,0,0,editorDp(6))})
        val input=android.widget.EditText(this).apply{this.hint=hint;setSingleLine(true);setText(pos?.filter.orEmpty())}
        val count=android.widget.TextView(this)
        val list=android.widget.ListView(this)
        val adapter=android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,mutableListOf<String>())
        list.adapter=adapter
        fun remember(){
            productionMenuPositions[stateKey]=ProductionMenuPosition(input.text.toString(),list.firstVisiblePosition,list.getChildAt(0)?.top?:0)
        }
        fun open(choice:BrowseChoice){
            remember();productionContextCloseDialog()
            if(productionBrowseAvailable(row))choice.action()
        }
        if(commands.isNotEmpty()){
            commands.forEach{c->layout.addView(productionMenuRow(c.label){open(c)})}
            layout.addView(productionMenuHeading("Alternate aliases"))
        }
        layout.addView(input);layout.addView(count)
        // Make more room for pinned alias commands on landscape tablets.
        val height=if(commands.isEmpty())editorDp(330)else minOf(editorDp(240),(resources.displayMetrics.heightPixels*0.32).toInt()).coerceAtLeast(editorDp(100))
        layout.addView(list,android.widget.LinearLayout.LayoutParams(-1,height))
        var shown=items
        fun refresh(){
            val terms=input.text.toString().trim().lowercase(java.util.Locale.US).split(Regex("\\s+")).filter{it.isNotBlank()}
            shown=items.filter{v->val hay=(v.label+" "+v.search).lowercase(java.util.Locale.US);terms.all{hay.contains(it)}}
            count.text="${shown.size} / ${items.size}"+if(countLabel.isNotBlank())" $countLabel" else ""
            adapter.setNotifyOnChange(false);adapter.clear();adapter.addAll(shown.map{it.label});adapter.notifyDataSetChanged()
        }
        val returnBack={remember();back()}
        val b=android.app.AlertDialog.Builder(this).setTitle(title).setView(layout).setNegativeButton("Back"){_,_->returnBack()}
        productionBrowseShow(row,b,returnBack)
        val dialog=productionContextDialog as? android.app.AlertDialog?:return
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        input.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh();list.setSelection(0)}
            override fun afterTextChanged(s:android.text.Editable?){}
        })
        list.setOnItemClickListener{_,_,i,_->shown.getOrNull(i)?.let{open(it)}}
        refresh()
        if(pos!=null&&shown.isNotEmpty())list.post{if(dialog.isShowing)list.setSelectionFromTop(pos.index.coerceIn(0,shown.lastIndex),pos.top)}
    }
