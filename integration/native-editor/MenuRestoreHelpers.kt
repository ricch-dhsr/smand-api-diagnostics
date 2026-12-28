    private fun productionMenuHeading(label:String)=android.widget.TextView(this).apply{
        text=label;textSize=13f;setTypeface(null,android.graphics.Typeface.BOLD)
        setPadding(editorDp(8),editorDp(12),editorDp(8),editorDp(5))
    }
    private fun productionMenuRow(label:String,action:()->Unit)=android.widget.TextView(this).apply{
        text=label;textSize=16f;minHeight=editorDp(46);gravity=android.view.Gravity.CENTER_VERTICAL
        setPadding(editorDp(12),editorDp(8),editorDp(12),editorDp(8))
        val attrs=android.util.TypedValue()
        if(theme.resolveAttribute(android.R.attr.selectableItemBackground,attrs,true)&&attrs.resourceId!=0)setBackgroundResource(attrs.resourceId)
        isFocusable=true;isClickable=true;setOnClickListener{action()}
    }
    private fun productionReadableHistory(raw:String):String{
        val j=runCatching{org.json.JSONObject(raw)}.getOrNull()?:return "Historical record — full evidence available"
        val out=StringBuilder()
        val time=j.optString("date").ifBlank{
            j.optLong("timestamp_ms",0).takeIf{it>0}?.let{java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))}?:"Date not recorded"
        }
        out.append(time).append("\n").append(j.optString("action").ifBlank{j.optString("mode","Historical record")})
        fun snapshot(key:String,label:String){
            val ar=j.optJSONArray(key)?:return
            out.append("\n\n").append(label).append(":")
            if(ar.length()==0)out.append(" None")
            for(i in 0 until ar.length()){
                val p=ar.optJSONObject(i)?:continue
                out.append("\n#").append(p.optLong("id")).append(" — ").append(p.optString("address"))
                if(p.has("lat")&&p.has("lon"))out.append("\n").append(p.optString("lat")).append(", ").append(p.optString("lon"))
                val aliases=p.optJSONArray("aliases")
                if(aliases!=null){
                    val alt=(0 until aliases.length()).map{aliases.optString(it)}.filter{it.isNotBlank()&&it!=p.optString("address")}
                    out.append("\nAlternate aliases (").append(alt.size).append("): ").append(if(alt.isEmpty())"None" else alt.joinToString("\n"))
                }
            }
        }
        snapshot("before","Before");snapshot("after","After")
        if(j.has("old"))out.append("\nPrevious: ").append(j.optString("old"))
        if(j.has("new"))out.append("\nNew: ").append(j.optString("new"))
        if(j.has("selected"))out.append("\nSelected: ").append(j.optString("selected"))
        if(j.has("location_id"))out.append("\nLocation #").append(j.optLong("location_id"))
        if(j.has("evidence"))out.append("\nOriginal verification evidence retained in full record.")
        return out.toString()
    }
    private data class ProductionMenuPosition(val filter:String,val index:Int,val top:Int)
    private val productionMenuPositions=mutableMapOf<String,ProductionMenuPosition>()
