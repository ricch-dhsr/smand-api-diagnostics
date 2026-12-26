    // Dedicated office-only TEST activity. Never opens the authoritative database.
    private val editorMode get() = this is KnownGoodEditorActivity
    private val editorStore by lazy { NativeEditorStore(java.io.File(filesDir,"known_good_editor_test").apply{mkdirs()}) }
    private var editorEntries=emptyList<NativeEditorStore.Entry>()
    private var editorEntry:NativeEditorStore.Entry?=null
    private var editorCandidate:NativeEditorStore.Candidate?=null
    private var editorAssociation:NativeEditorStore.Entry?=null
    private var editorDraft=""
    private var editorSplit:String?=null
    private var editorQueue=emptyList<Long>()
    private var editorQueueIndex=0
    private var editorRow:org.json.JSONObject?=null
    private var editorPickerToken:String?=null
    private var editorMapFirst=false
    private var editorBusy=false
    private var editorContextEnabled=false
    private val editorContextIds=mutableMapOf<String,Long>()
    private val editorMarkerIds=mutableMapOf<String,Map<String,List<Long>>>()
    private val editorFilters=mutableMapOf<String,String>()
    private val editorScroll=mutableMapOf<String,Int>()
    private val editorWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun editorDp(n:Int)=(n*resources.displayMetrics.density+0.5f).toInt()
    private fun editorAlert(message:String){android.app.AlertDialog.Builder(this).setTitle("Known-good editor — TEST ONLY").setMessage(message).setPositiveButton("OK",null).show()}
    private fun editorForeground(){reviewCloseOverlay();startActivity(Intent(this,javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))}
    private fun editorConfirm(title:String,msg:String,action:()->Unit){editorForeground();android.app.AlertDialog.Builder(this).setTitle(title+" — TEST ONLY").setMessage(msg).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->action()}.show()}
    private fun editorText(title:String,base:String,action:(String)->Unit){
        editorForeground();val input=android.widget.EditText(this).apply{setSingleLine(true);setText(base);selectAll()}
        android.app.AlertDialog.Builder(this).setTitle(title).setView(input).setNegativeButton("Cancel",null).setPositiveButton("Continue"){_,_->val t=input.text.toString().trim();if(t.isNotBlank())action(t)else editorAlert("Enter a value")}.show()
    }
    private fun editorReload(){
        editorEntries=editorStore.entries()
        productionKnownRemove()
        productionKnownPoints=editorEntries.map{KnownGoodReferenceSnapshot.Point(it.id,it.address,it.lat,it.lon,it.by,it.date,it.aliases)}
        productionKnownState=if(productionKnownEnabled)"ready" else "off"
    }
    private fun editorChoose(title:String,key:String,items:List<NativeEditorStore.Choice>,cancel:()->Unit={}){
        editorForeground()
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(12),editorDp(8),editorDp(12),editorDp(8))}
        val input=android.widget.EditText(this).apply{hint="Filter";setSingleLine(true);setText(editorFilters[key].orEmpty())}
        val count=android.widget.TextView(this)
        val list=android.widget.ListView(this)
        val adapter=android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,mutableListOf<String>())
        list.adapter=adapter
        panel.addView(input);panel.addView(count);panel.addView(list,android.widget.LinearLayout.LayoutParams(-1,editorDp(360)))
        val dialog=android.app.AlertDialog.Builder(this).setTitle(title).setView(panel).setNegativeButton("Back"){_,_->cancel()}.create()
        var shown=items
        fun refresh(){val q=input.text.toString().trim().lowercase(java.util.Locale.US).split(Regex("\\s+")).filter{it.isNotBlank()};shown=items.filter{v->q.all{v.search.lowercase(java.util.Locale.US).contains(it)}};adapter.clear();adapter.addAll(shown.map{it.label});count.text="${shown.size} / ${items.size}"}
        refresh();list.setSelection(editorScroll[key]?:0)
        input.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){editorFilters[key]=s.toString();refresh();list.setSelection(0)};override fun afterTextChanged(s:android.text.Editable?){} })
        list.setOnItemClickListener{_,_,i,_->editorScroll[key]=list.firstVisiblePosition;val v=shown.getOrNull(i);dialog.dismiss();v?.action?.invoke()}
        dialog.setOnCancelListener{cancel()};dialog.show()
    }
    private fun editorAction(action:()->Long,after:(Long)->Unit){
        if(editorBusy)return
        editorBusy=true;val wait=android.app.ProgressDialog.show(this,"TEST database","Backing up and checking…",true,false)
        editorWorker.execute{
            val result=runCatching{action()}
            runOnUiThread{if(isDestroyed)return@runOnUiThread;wait.dismiss();editorBusy=false
                result.fold(onSuccess={id->try{editorReload();after(id)}catch(e:Exception){editorAlert(e.message?:"Reload failed")}},onFailure={editorAlert(it.message?:"Edit failed")})
            }
        }
    }
    private fun editorPoint(label:String,lat:Double,lon:Double,color:String="#f5a23a")=org.json.JSONObject().put("label",label).put("lat",lat).put("lon",lon).put("color",color)
    private fun editorCenter():DoubleArray?=try{mAidlHelper?.nativeEditorMapCenter()}catch(_:Exception){null}
    private fun editorAnchor():org.json.JSONObject=editorRow?.optJSONArray("points")?.optJSONObject(0)?:editorCenter()?.let{editorPoint("Map center",it[0],it[1]).put("center_only",true)}?:editorPoint("Service area",42.6,-72.3).put("center_only",true)
    private fun editorMakeRow(address:String,pts:List<org.json.JSONObject>):org.json.JSONObject{
        val arr=org.json.JSONArray();(if(pts.isEmpty())listOf(editorAnchor())else pts).forEach{arr.put(it)}
        return org.json.JSONObject().put("address",address).put("reason","EDITOR TEST ONLY").put("points",arr)
    }
    private fun editorShow(row:org.json.JSONObject,selected:org.json.JSONObject?=null,fit:Boolean=true){
        editorRow=row;reviewRows=org.json.JSONArray().put(row)
        if(!android.provider.Settings.canDrawOverlays(this)){editorForeground();editorAlert("Enable this app's display-over-other-apps permission to use the map.");return}
        if(mAidlHelper?.isTaskerServiceConnected()!=true){editorForeground();editorAlert("OsmAnd is not connected. Open OsmAnd and retry View map.");return}
        editorInstallCallback()
        reviewMap(row,selected,fit)
    }
    private fun editorMapAll(){
        editorEntry=null;editorCandidate=null;editorAssociation=null;editorDraft="";editorSplit=null
        val pt=(editorCenter()?.let{editorPoint("Map center",it[0],it[1])}?:editorAnchor()).put("center_only",true)
        editorShow(editorMakeRow("TEST · All known-good locations",listOf(pt)),null,false)
    }
    private fun editorHome(){
        reviewCloseOverlay()
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(12),editorDp(12),editorDp(12),editorDp(12))}
        val title=android.widget.TextView(this).apply{textSize=20f;text="Known-good database editor — TEST ONLY";setTextColor(0xffa33c19.toInt())}
        panel.addView(title)
        fun b(label:String,act:()->Unit){panel.addView(android.widget.Button(this).apply{text=label;setOnClickListener{act()}})}
        if(!editorStore.file.exists()){
            panel.addView(android.widget.TextView(this).apply{text="Import the supplied marked TEST SQLite. Production and the old experimental database are not accessed."})
            b("Import test database"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),15910)}
        }else{
            try{if(editorEntries.isEmpty())editorReload()}catch(e:Exception){editorAlert(e.message?:"Cannot open test fixture");return}
            panel.addView(android.widget.TextView(this).apply{text="${editorEntries.size} known-good locations • isolated copy"})
            if(editorRow!=null)b("Resume current map / pending selection"){editorRow?.let{editorShow(it,reviewCustom,false)}}
            b("Map of all known-good locations"){editorMapAll()}
            b("Search known-good / aliases"){editorList(editorEntries,"Known-good locations","all")}
            b("Add location — address first"){editorMapFirst=false;editorNew(null)}
            b("Add location — map first"){editorMapFirst=true;editorNew(null);editorPick()}
            b("Unresolved migration audit"){editorAudit()}
            b("Trailer parks"){editorList(editorEntries.filter{e->Regex("(?i)leisure woods|519 east river|739 daniel shays|lori circle|113 new athol|pioneer place").containsMatchIn((e.aliases+e.address).joinToString(" "))},"Trailer parks","parks",true)}
            b("Stacked / coincident locations"){val groups=editorEntries.groupBy{Pair(kotlin.math.round(it.lat*100000),kotlin.math.round(it.lon*100000))};editorList(groups.values.filter{it.size>1}.flatten(),"Coincident locations","stacked",true)}
            b("Intentional edit queue (${editorQueue.size})"){editorQueueMenu()}
            b("Edit history"){val items=editorStore.history().map{raw->val j=runCatching{org.json.JSONObject(raw)}.getOrNull();NativeEditorStore.Choice(j?.optString("action").orEmpty().ifBlank{"Historical record"},raw){editorAlert(raw)}};editorChoose("History","history",items)}
            b("Undo latest editor change"){editorConfirm("Undo latest edit","Restore its verified pre-edit snapshot. Back up current test copy first."){editorAction({editorStore.undo();0L}){editorHome()}}}
            b("Export test database"){startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Oil_Route_Known_Good_Editor_TEST.sqlite"),15911)}
        }
        b("Close editor"){editorCleanup();finish()}
        setContentView(android.widget.ScrollView(this).apply{addView(panel)})
    }
    private fun editorList(entries:List<NativeEditorStore.Entry>,title:String,key:String,queue:Boolean=false){
        if(queue){editorQueue=entries.map{it.id};editorQueueIndex=0}
        editorChoose(title,key,entries.map{e->NativeEditorStore.Choice(e.address+"  #"+e.id+" • "+e.aliases.size+" aliases",(e.aliases+e.address+e.id.toString()).joinToString(" ")){if(queue)editorQueueIndex=editorQueue.indexOf(e.id);editorOpen(e.id)}},{editorHome()})
    }
    private fun editorQueueMenu(){
        val choices=mutableListOf<NativeEditorStore.Choice>()
        choices.add(NativeEditorStore.Choice("Add locations to edit queue"){editorQueuePick()})
        if(editorQueue.isNotEmpty()){
            choices.add(NativeEditorStore.Choice("Start / resume queue"){editorQueueIndex=editorQueueIndex.coerceIn(0,editorQueue.lastIndex);editorOpen(editorQueue[editorQueueIndex])})
            choices.add(NativeEditorStore.Choice("Clear queue"){editorQueue=emptyList();editorQueueIndex=0;editorQueueMenu()})
            for(id in editorQueue){val e=editorEntries.firstOrNull{it.id==id}?:continue;choices.add(NativeEditorStore.Choice("Remove: "+e.address,e.address){editorQueue=editorQueue.filter{it!=id};editorQueueIndex=0;editorQueueMenu()})}
        }
        editorChoose("Intentional edit queue","queue-menu",choices,{editorHome()})
    }
    private fun editorQueuePick(){
        editorChoose("Add locations to queue — select one at a time","queue-pick",editorEntries.map{e->NativeEditorStore.Choice((if(e.id in editorQueue)"✓ " else "+ ")+e.address+" #"+e.id,(e.aliases+e.address).joinToString(" ")){editorQueue=if(e.id in editorQueue)editorQueue.filter{it!=e.id}else editorQueue+e.id;editorQueuePick()}},{editorQueueMenu()})
    }
    private fun editorTarget(e:NativeEditorStore.Entry){
        val c=editorCandidate
        if(c==null){editorOpen(e.id);return}
        val row=editorRow?:return
        editorForeground()
        android.app.AlertDialog.Builder(this).setTitle(e.address+" #"+e.id)
            .setItems(arrayOf("Compare as possible alias target","Edit known-good location instead")){_,i->
                if(i==0)editorCompareTarget(e,c,row)else editorOpen(e.id)
            }.setNegativeButton("Back"){_,_->editorShow(row,reviewCustom,false)}.show()
    }
    private fun editorCompareTarget(e:NativeEditorStore.Entry,c:NativeEditorStore.Candidate,row:org.json.JSONObject){
        editorAssociation=e
        val pt=editorPoint("Proposed alias target #"+e.id+": "+e.address,e.lat,e.lon,"#df4040")
        editorShow(row,pt,true)
    }
    private fun editorOpen(id:Long){
        val e=editorEntries.firstOrNull{it.id==id}?:run{editorAlert("Location no longer exists");return}
        editorEntry=e;editorCandidate=null;editorAssociation=null;editorDraft=e.address;editorSplit=null
        editorShow(editorMakeRow("TEST · "+e.address+" (#"+e.id+")",listOf(editorPoint("Known good #"+e.id,e.lat,e.lon,productionKnownColor))),null,true)
    }
    private fun editorAudit(){
        val all=editorStore.candidates().filter{it.status=="pending"}
        editorChoose("Unresolved migration ("+all.size+")","audit",all.map{c->
            val e=c.evidence;NativeEditorStore.Choice(e.optString("raw_address")+" • "+e.optString("category"),e.toString()){editorOpenCandidate(c)}
        },{editorHome()})
    }
    private fun editorOpenCandidate(c:NativeEditorStore.Candidate){
        editorEntry=null;editorCandidate=c;editorAssociation=null;editorSplit=null;val e=c.evidence
        editorDraft=e.optString("canonical").ifBlank{e.optString("raw_address")}
        val pts=mutableListOf<org.json.JSONObject>();e.optJSONArray("legacy_xy")?.let{if(it.length()==2&&productionValid(it.optDouble(0),it.optDouble(1)))pts.add(editorPoint("Historical saved coordinates",it.getDouble(0),it.getDouble(1),"#4285f4"))}
        e.optJSONArray("massgis")?.let{arr->for(i in 0 until arr.length()){val m=arr.optJSONObject(i)?:continue;if(productionValid(m.optDouble("lat"),m.optDouble("lon")))pts.add(editorPoint("MassGIS #"+m.optLong("id"),m.getDouble("lat"),m.getDouble("lon")))}}
        editorShow(editorMakeRow("TEST audit · "+editorDraft,pts),null,true)
    }
    private fun editorNextAudit(){
        val id=editorCandidate?.id
        val ordered=editorStore.candidates();val i=ordered.indexOfFirst{it.id==id}
        val remaining=(ordered.drop(i+1)+ordered.take((i+1).coerceAtLeast(0))).filter{it.status=="pending"}
        if(remaining.isEmpty())editorHome()else editorOpenCandidate(remaining.first())
    }
    private fun editorNew(selected:org.json.JSONObject?){
        editorEntry=null;editorCandidate=null;editorAssociation=null;editorDraft="";editorSplit=null
        val row=editorMakeRow("TEST · New known-good location",emptyList());editorRow=row;reviewCustom=selected
        if(!editorMapFirst)editorAddress(selected)
    }
    private fun editorAddress(selected:org.json.JSONObject?){
        editorForeground()
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(10),editorDp(10),editorDp(10),editorDp(10))}
        val input=android.widget.EditText(this).apply{hint="Start typing number, street, town or lot";setSingleLine(true);setText(editorDraft)}
        val count=android.widget.TextView(this);val list=android.widget.ListView(this)
        val adapter=android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,mutableListOf<String>());list.adapter=adapter
        panel.addView(input);panel.addView(count);panel.addView(list,android.widget.LinearLayout.LayoutParams(-1,editorDp(330)))
        val dialog=android.app.AlertDialog.Builder(this).setTitle("Search MassGIS / known good").setView(panel).setNegativeButton("Back",null).setPositiveButton("Use entered address",null).create()
        var suggestions=emptyList<NativeEditorStore.Suggestion>();var gen=0
        fun refresh(){
            val q=input.text.toString().trim();val g=++gen;count.text=if(q.length<2)"Type at least 2 characters" else "Searching offline…"
            if(q.length<2){adapter.clear();suggestions=emptyList();return}
            productionHandler.postDelayed({
                if(g!=gen||!dialog.isShowing)return@postDelayed
                val terms=q.lowercase(java.util.Locale.US).split(Regex("[^a-z0-9]+")).filter{it.isNotBlank()}
                val known=editorEntries.filter{e->terms.all{(e.aliases+e.address).joinToString(" ").lowercase(java.util.Locale.US).contains(it)}}.take(30).map{NativeEditorStore.Suggestion(it.address,it.lat,it.lon,"Known good #"+it.id,-it.id)}
                editorWorker.execute{val result=runCatching{editorStore.suggestions(q)};runOnUiThread{if(g!=gen||!dialog.isShowing||isDestroyed)return@runOnUiThread
                    suggestions=known+result.getOrElse{emptyList()};adapter.clear();adapter.addAll(suggestions.map{it.address+"\n"+it.label});count.text="${suggestions.size} shown (up to 100 MassGIS + 30 known good)"+if(result.isFailure)" • MassGIS search failed" else ""
                }}
            },220L)
        }
        fun use(a:String,pt:NativeEditorStore.Suggestion?){
            editorDraft=a
            val points=if(pt!=null)listOf(editorPoint(pt.label,pt.lat,pt.lon,if(pt.id<0)productionKnownColor else "#f5a23a"))else emptyList()
            editorShow(editorMakeRow("TEST · "+a,points),selected,true)
        }
        input.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()};override fun afterTextChanged(s:android.text.Editable?){} })
        list.setOnItemClickListener{_,_,i,_->val p=suggestions.getOrNull(i)?:return@setOnItemClickListener;dialog.dismiss();if(p.id<0&&editorCandidate==null&&selected==null)editorOpen(-p.id)else use(p.address,p)}
        dialog.show();dialog.getButton(-1).setOnClickListener{val a=input.text.toString().trim();if(a.isBlank())return@setOnClickListener;dialog.dismiss();use(a,null)};refresh()
    }
    private fun editorPick(){
        editorAssociation=null;editorForeground()
        val row=editorRow?:editorMakeRow("TEST · New location",emptyList())
        val arr=org.json.JSONArray()
        val anchor=if(editorMapFirst)editorCenter()?.let{editorPoint("Map center",it[0],it[1])}?:editorAnchor() else reviewCustom?:row.getJSONArray("points").getJSONObject(0)
        arr.put(anchor);val pts=row.getJSONArray("points");for(i in 0 until pts.length())arr.put(pts.getJSONObject(i))
        val token=java.util.UUID.randomUUID().toString();editorPickerToken=token
        try{startActivityForResult(Intent().setClassName("com.routeviewer.maplibre","com.routeviewer.maplibre.CustomPickerActivity").putExtra("points",arr.toString()).putExtra("address",editorDraft.ifBlank{"Select new known-good location"}).putExtra("request_id",token),15912)}
        catch(e:Exception){editorPickerToken=null;editorAlert("Custom picker unavailable: "+e.message)}
    }
    private fun editorPaste(){editorAssociation=null;editorText("Paste latitude, longitude",""){s->
        val p=s.split(",");val lat=p.getOrNull(0)?.trim()?.toDoubleOrNull();val lon=p.getOrNull(1)?.trim()?.toDoubleOrNull()
        if(lat==null||lon==null||!productionValid(lat,lon)){editorAlert("Invalid coordinates");return@editorText}
        val pt=editorPoint("Selected: pasted",lat,lon,"#df4040");if(editorDraft.isBlank())editorAddress(pt)else editorRow?.let{editorShow(it,pt,false)}
    }}
    private fun editorSave(row:org.json.JSONObject){
        val p=reviewCustom?:return;val lat=p.getDouble("lat");val lon=p.getDouble("lon");val e=editorEntry;val c=editorCandidate;val split=editorSplit
        val nearby=editorEntries.filter{it.id!=e?.id}.filter{v->val d=FloatArray(1);android.location.Location.distanceBetween(lat,lon,v.lat,v.lon,d);d[0]<1f}
        val name=split?:editorDraft
        editorConfirm(if(split!=null)"Split alias" else if(e!=null)"Move known-good location" else "Add known-good location",
            name+"\n"+lat+", "+lon+"\n"+(if(nearby.isNotEmpty())"Shares a point with: "+nearby.joinToString{it.address+". #"+it.id}+"\nConfirm only if independently verified.\n" else "")+"Only the isolated test database changes."){
            editorAction({if(split!=null&&e!=null)editorStore.split(e,split,lat,lon)else if(e!=null)editorStore.relocate(e,lat,lon)else editorStore.add(name,lat,lon,c?.id)}){id->editorSplit=null;if(c!=null)editorNextAudit()else editorOpen(id)}
        }
    }
    private fun editorAliases(e:NativeEditorStore.Entry){
        val entries=mutableListOf(NativeEditorStore.Choice("Add alias"){editorText("New alias",e.address){a->editorConfirm("Add alias",a+" → #"+e.id){editorAction({editorStore.alias(e,a)}){editorOpen(it)}}}})
        entries.add(NativeEditorStore.Choice("Rename primary (keep old as alias)"){editorText("Primary address",e.address){a->editorConfirm("Rename primary",e.address+" → "+a){editorAction({editorStore.rename(e,a)}){editorOpen(it)}}}})
        for(a in e.aliases.filter{it!=e.address})entries.add(NativeEditorStore.Choice(a){editorChoose("Alias: "+a,"alias-actions",listOf(
            NativeEditorStore.Choice("Create new alias from this address"){editorText("New alias",a){v->editorConfirm("Add alias",v+" → #"+e.id){editorAction({editorStore.alias(e,v)}){editorOpen(it)}}}},
            NativeEditorStore.Choice("Edit alias"){editorText("Edit alias",a){v->editorConfirm("Edit alias",a+" → "+v){editorAction({editorStore.alias(e,v,a)}){editorOpen(it)}}}},
            NativeEditorStore.Choice("Remove alias"){editorConfirm("Remove alias",a){editorAction({editorStore.removeAlias(e,a)}){editorOpen(it)}}},
            NativeEditorStore.Choice("Move alias to new location"){editorSplit=a;editorPick()}
        ))})
        editorChoose("Aliases #"+e.id,"aliases-"+e.id,entries,{editorOpen(e.id)})
    }
    private fun editorAssociate(c:NativeEditorStore.Candidate){
        val a=c.evidence.optString("raw_address")
        editorChoose("Choose existing location for alias","associate",editorEntries.map{e->NativeEditorStore.Choice(e.address+" #"+e.id,(e.aliases+e.address).joinToString(" ")){
            editorRow?.let{editorCompareTarget(e,c,it)}
        }},{editorOpenCandidate(c)})
    }
    private fun editorNearby(center:DoubleArray?=editorCenter()){
        val c=center?:run{editorAlert("Map center unavailable; use address search");return}
        val ranked=editorEntries.map{e->val d=FloatArray(1);android.location.Location.distanceBetween(c[0],c[1],e.lat,e.lon,d);Pair(e,d[0])}.sortedBy{it.second}.take(40)
        editorChoose("Select exact known-good location near map center","nearby",ranked.map{(e,d)->NativeEditorStore.Choice(e.address+" #"+e.id+" • "+d.toInt()+" m",(e.aliases+e.address).joinToString(" ")){editorTarget(e)}},{editorRow?.let{editorShow(it,reviewCustom,false)}})
    }
    private fun editorInstallCallback(){
        if(editorContextEnabled)return
        val helper=mAidlHelper?:return
        helper.setContextButtonClickListener { buttonId,pointId,layerId ->
            runOnUiThread{
                if(buttonId!=15790||isDestroyed||editorBusy)return@runOnUiThread
                val ids=editorMarkerIds[layerId]?.get(pointId)?:return@runOnUiThread
                if(ids.size==1)editorEntries.firstOrNull{it.id==ids.first()}?.let{editorTarget(it)}else editorChoose("Stacked marker — choose exact location","marker-stack",editorEntries.filter{it.id in ids}.map{e->NativeEditorStore.Choice(e.address+" #"+e.id,(e.aliases+e.address).joinToString(" ")){editorTarget(e)}})
            }
        }
        editorContextEnabled=true
    }
    private fun editorRegisterMarkerLayer(layer:String,batch:KnownGoodReferenceSnapshot.Batch){
        val map=batch.groups.associate{g->"kg_"+g.first().id to g.points.map{it.id}}
        editorMarkerIds[layer]=map
        val id=mAidlHelper?.nativeEditorContext(layer,packageName,layer,map.keys.toList())?:-1L
        if(id>=0)editorContextIds[layer]=id
    }
    private fun editorRemoveContextButtons(){
        for((layer,id) in editorContextIds)try{mAidlHelper?.removeContextMenuButtons(layer,id)}catch(_:Exception){}
        editorContextIds.clear();editorMarkerIds.clear()
    }
    private fun editorFitAll(){
        if(editorEntries.isEmpty())return
        val lat=(editorEntries.minOf{it.lat}+editorEntries.maxOf{it.lat})/2
        val lon=(editorEntries.minOf{it.lon}+editorEntries.maxOf{it.lon})/2
        val span=maxOf(editorEntries.maxOf{it.lon}-editorEntries.minOf{it.lon},(editorEntries.maxOf{it.lat}-editorEntries.minOf{it.lat})/kotlin.math.cos(Math.toRadians(lat)))
        val zoom=if(span<=0)19 else kotlin.math.floor(kotlin.math.log2(360.0*240/(256*span))).toInt().coerceIn(3,19)
        mAidlHelper?.setMapLocation(lat,lon,zoom,0f,true);mAidlHelper?.refreshMap()
    }
    private fun editorControls(row:org.json.JSONObject,control:(String,()->Unit)->android.widget.TextView){
        val e=editorEntry;val c=editorCandidate
        control("Database editor — TEST ONLY"){editorForeground();editorHome()}
        control("Fit markers"){if(e==null&&c==null&&editorDraft.isBlank())editorFitAll()else editorShow(row,reviewCustom,true)}
        val kg=control(productionKnownLabel()){productionKnownToggle(row,true)};productionKnownMapLabel=java.lang.ref.WeakReference(kg);productionKnownRefreshLabel()
        control("Select known good near map center"){editorNearby()}
        control("Search known-good / aliases"){editorList(editorEntries,"Known-good locations","all")}
        if(editorQueue.isNotEmpty()){control("Previous in edit queue"){editorQueueIndex=(editorQueueIndex-1).coerceAtLeast(0);editorOpen(editorQueue[editorQueueIndex])};control("Next in edit queue"){editorQueueIndex=(editorQueueIndex+1).coerceAtMost(editorQueue.lastIndex);editorOpen(editorQueue[editorQueueIndex])}}
        if(c!=null){control("Historical evidence / reason"){editorForeground();editorAlert(c.evidence.optString("raw_address")+"\n"+c.evidence.optString("reason")+"\n"+c.evidence.optString("category"))};control("Add as alias of existing known good"){editorAssociate(c)};control("Defer / next candidate"){val next=editorStore.candidates().filter{it.status=="pending"};val i=next.indexOfFirst{it.id==c.id};if(next.size>1)editorOpenCandidate(next[(i+1)%next.size])else editorForeground().also{editorHome()}}}
        if(e!=null){
            control(if(e.id in editorQueue)"Remove current from edit queue" else "Add current to edit queue"){editorQueue=if(e.id in editorQueue)editorQueue.filter{it!=e.id}else editorQueue+e.id;editorQueueIndex=editorQueue.indexOf(e.id).coerceAtLeast(0);editorShow(row,reviewCustom,false)}
            control("Edit primary / aliases (${e.aliases.size})"){editorAliases(e)}
            control("Merge another known-good into #"+e.id){editorChoose("Choose source — current location retained","merge",editorEntries.filter{it.id!=e.id}.map{other->NativeEditorStore.Choice(other.address+" #"+other.id,(other.aliases+other.address).joinToString(" ")){editorConfirm("Merge locations","Keep "+e.address+" #"+e.id+"\nMerge "+other.address+" #"+other.id+"\nEvidence-bearing sources are held."){editorAction({editorStore.merge(e,other)}){editorOpen(it)}}}})}
        }
        for(pt in reviewLivePoints(row))control("Select: "+pt.optString("label")){editorAssociation=null;editorShow(row,org.json.JSONObject(pt.toString()).put("color","#df4040").put("label","Selected: "+pt.optString("label")),false)}
        if(reviewCustom!=null){
            val target=editorAssociation
            if(target!=null && c!=null)control("Confirm alias → #"+target.id){editorConfirm("Associate historical address",c.evidence.optString("raw_address")+" → "+target.address+" #"+target.id+"\nExisting coordinates unchanged."){editorAction({editorStore.alias(target,c.evidence.optString("raw_address"),null,c.id)}){editorAssociation=null;editorNextAudit()}}}.setBackgroundColor(0xff28794b.toInt())
            else control("Save selected coordinates — TEST ONLY"){editorSave(row)}.setBackgroundColor(0xff28794b.toInt())
            control("Cancel selection"){editorAssociation=null;editorSplit=null;editorShow(row,null,false)}
        }
        if(editorDraft.isNotBlank()){
            control("Custom location / map"){editorPick()}
            control("Paste coordinates"){editorPaste()}
            control("Offline OsmAnd address search"){editorAssociation=null;productionOfflineSearch(row)}
            control("Details / Location View"){editorForeground();val p=reviewCustom?:row.getJSONArray("points").getJSONObject(0);try{LocationViewService.open(this,p.getDouble("lat"),p.getDouble("lon"))}catch(t:Exception){editorAlert("Location View unavailable")}}
        }else{
            control("Add new location from map"){editorMapFirst=true;editorPick()}
            control("Add new known good by address"){editorAddress(null)}
        }
        control("Provider marker visibility"){productionMarkerVisibility(row)}
        control(if(reviewStack)"Stacking: ON" else "Stacking: OFF"){reviewStack=!reviewStack;editorShow(row,reviewCustom,false)}
        control("Return to editor menu"){editorForeground();editorHome()}
    }
    private fun editorActivityResult(request:Int,result:Int,data:Intent?){
        if(request==15912){
            val token=editorPickerToken;editorPickerToken=null
            if(result==RESULT_OK&&token!=null&&data!=null&&data.getStringExtra("request_id")==token){
                val lat=data.getDoubleExtra("lat",Double.NaN);val lon=data.getDoubleExtra("lon",Double.NaN)
                if(productionValid(lat,lon)){val p=editorPoint("Selected: custom location",lat,lon,"#df4040");val mapFirst=editorMapFirst;editorMapFirst=false;if(mapFirst||editorDraft.isBlank())editorAddress(p)else editorRow?.let{editorShow(it,p,false)};return}
            }
            editorMapFirst=false;editorHome();return
        }
        if(result!=RESULT_OK||data?.data==null)return
        try{
            if(request==15910){val temp=java.io.File(editorStore.file.parentFile,"import.sqlite");contentResolver.openInputStream(data.data!!)?.use{input->temp.outputStream().use{out->input.copyTo(out)}}?:error("Cannot read file");editorStore.install(temp);editorReload();editorHome()}
            if(request==15911){val temp=java.io.File(cacheDir,"editor_export.sqlite");editorStore.export(temp);contentResolver.openOutputStream(data.data!!)?.use{out->temp.inputStream().use{it.copyTo(out)}}?:error("Cannot export");temp.delete();editorAlert("Test database exported")}
        }catch(e:Exception){editorAlert(e.message?:"File operation failed")}
    }
    fun editorBack(){if(editorBusy)return;editorHome()}
    fun editorCleanup(){if(!editorMode)return;productionFinished=true;productionHandler.removeCallbacksAndMessages(null);productionKnownRemove();reviewCloseOverlay();try{mAidlHelper?.removeMapLayer(reviewLayer);mAidlHelper?.removeMapLayer(reviewSelectedLayer);mAidlHelper?.refreshMap()}catch(_:Exception){};editorWorker.shutdown()}
