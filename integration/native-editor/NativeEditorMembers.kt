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
    private var editorQueueLoaded=false
    private var editorParks=emptyMap<Long,NativeEditorStore.ParkInfo>()
    private var editorOrigin="all"
    private var editorMapActive=false
    private var editorDialogReturn:(()->Unit)?=null
    private var editorPickerReturn:(()->Unit)?=null
    private var editorNewReturn:(()->Unit)?=null
    private var editorProviderContext:Long=-1L
    private var editorProviderPoints=emptyMap<String,List<org.json.JSONObject>>()
    private val editorQueuePrefs get()=getSharedPreferences("native_editor_intentional_queue_v2",MODE_PRIVATE)
    private fun editorLoadQueue(){
        if(editorQueueLoaded)return
        editorQueueLoaded=true
        val a=runCatching{org.json.JSONArray(editorQueuePrefs.getString("ids","[]"))}.getOrElse{org.json.JSONArray()}
        editorQueue=(0 until a.length()).map{a.optLong(it,-1)}.filter{it>0}.distinct()
    }
    private fun editorQueueIds()=editorQueue.filter{id->editorEntries.any{it.id==id}}
    // The only queue writer. Invoked only by explicit Add, Remove or Clear commands.
    private fun editorSetQueue(ids:List<Long>){
        editorQueue=ids.distinct()
        editorQueueIndex=editorQueueIndex.coerceIn(0,maxOf(0,editorQueueIds().lastIndex))
        editorQueuePrefs.edit().putString("ids",org.json.JSONArray(editorQueue).toString()).apply()
    }
    private var editorRow:org.json.JSONObject?=null
    private var editorPickerToken:String?=null
    private var editorMapFirst=false
    private var editorBusy=false
    private var editorContextEnabled=false
    private val editorContextIds=mutableMapOf<String,Long>()
    private val editorMarkerIds=mutableMapOf<String,Map<String,List<Long>>>()
    private val editorFilters=mutableMapOf<String,String>()
    private val editorScroll=mutableMapOf<String,Pair<Int,Int>>()
    private val editorWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun editorDp(n:Int)=(n*resources.displayMetrics.density+0.5f).toInt()
    private fun editorForeground(){reviewCloseOverlay();startActivity(Intent(this,javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))}
    private fun editorReturn(){
        val back=editorDialogReturn;editorDialogReturn=null
        if(back!=null)back()else if(editorMapActive && editorRow!=null)editorShow(editorRow!!,reviewCustom,false)else editorHome()
    }
    private fun editorAlert(message:String){
        val back=editorDialogReturn
        val resume=editorMapActive
        if(resume)editorForeground()
        android.app.AlertDialog.Builder(this).setTitle("Known-good editor — TEST ONLY").setMessage(message)
            .setPositiveButton("OK"){_,_->if(back!=null||resume)editorReturn()}
            .setOnCancelListener{if(back!=null||resume)editorReturn()}.show()
    }
    private fun editorConfirm(title:String,msg:String,action:()->Unit){
        editorForeground();val parent=editorDialogReturn
        fun back(){editorDialogReturn=parent;editorReturn()}
        android.app.AlertDialog.Builder(this).setTitle(title+" — TEST ONLY").setMessage(msg).setNegativeButton("Cancel"){_,_->back()}
            .setOnCancelListener{back()}.setPositiveButton("Confirm"){_,_->editorDialogReturn={editorDialogReturn=parent;editorConfirm(title,msg,action)};action()}.show()
    }
    private fun editorText(title:String,base:String,action:(String)->Unit){
        editorForeground();val parent=editorDialogReturn
        val input=android.widget.EditText(this).apply{setSingleLine(true);setText(base);selectAll()}
        fun back(){editorDialogReturn=parent;editorReturn()}
        val dialog=android.app.AlertDialog.Builder(this).setTitle(title).setView(input).setNegativeButton("Cancel"){_,_->back()}
            .setOnCancelListener{back()}.setPositiveButton("Continue",null).create()
        dialog.show();dialog.getButton(-1).setOnClickListener{
            val t=input.text.toString().trim();if(t.isBlank()){input.error="Enter a value";return@setOnClickListener}
            dialog.dismiss();editorDialogReturn={editorDialogReturn=parent;editorText(title,t,action)};action(t)
        }
    }
    private fun editorReload(){
        editorEntries=editorStore.entries();editorParks=editorStore.parks();editorLoadQueue()
        productionKnownRemove()
        productionKnownPoints=editorEntries.map{KnownGoodReferenceSnapshot.Point(it.id,it.address,it.lat,it.lon,it.by,it.date,it.aliases)}
        productionKnownState=if(productionKnownEnabled)"ready" else "off"
    }
    private fun editorChoose(title:String,key:String,items:List<NativeEditorStore.Choice>,cancel:(()->Unit)?=null,commands:List<NativeEditorStore.Choice> = emptyList()){
        editorForeground();val parent=editorDialogReturn
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(12),editorDp(8),editorDp(12),editorDp(8))}
        val input=android.widget.EditText(this).apply{hint="Filter";setSingleLine(true);setText(editorFilters[key].orEmpty())}
        val count=android.widget.TextView(this);val list=android.widget.ListView(this)
        val adapter=android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,mutableListOf<String>())
        list.adapter=adapter;panel.addView(input);panel.addView(count)
        val commandBar=android.widget.LinearLayout(this).apply{orientation=0}
        if(commands.isNotEmpty())panel.addView(commandBar)
        panel.addView(list,android.widget.LinearLayout.LayoutParams(-1,editorDp(360)))
        fun remember(){editorScroll[key]=Pair(list.firstVisiblePosition,list.getChildAt(0)?.top?:0)}
        fun back(){remember();editorDialogReturn=parent;if(cancel!=null)cancel()else editorReturn()}
        val dialog=android.app.AlertDialog.Builder(this).setTitle(title).setView(panel).setNegativeButton("Back"){_,_->back()}.create()
        var shown=items
        fun refresh(){val q=input.text.toString().trim().lowercase(java.util.Locale.US).split(Regex("\\s+")).filter{it.isNotBlank()};shown=items.filter{v->q.all{v.search.lowercase(java.util.Locale.US).contains(it)}};adapter.clear();adapter.addAll(shown.map{it.label});count.text="${shown.size} / ${items.size}"}
        fun open(v:NativeEditorStore.Choice){remember();dialog.dismiss();editorDialogReturn={editorDialogReturn=parent;editorChoose(title,key,items,cancel,commands)};v.action()}
        refresh();editorScroll[key]?.let{pos->list.post{list.setSelectionFromTop(pos.first,pos.second)}}
        input.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){editorFilters[key]=s.toString();refresh();list.setSelection(0)};override fun afterTextChanged(s:android.text.Editable?){} })
        list.setOnItemClickListener{_,_,i,_->shown.getOrNull(i)?.let{open(it)}}
        for(v in commands)commandBar.addView(android.widget.Button(this).apply{text=v.label;setOnClickListener{open(v)}},android.widget.LinearLayout.LayoutParams(0,-2,1f))
        dialog.setOnCancelListener{back()};dialog.show()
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
        val arr=org.json.JSONArray();(if(pts.isEmpty())listOf(org.json.JSONObject(editorAnchor().toString()).put("center_only",true))else pts).forEach{arr.put(it)}
        return org.json.JSONObject().put("address",address).put("reason","EDITOR TEST ONLY").put("points",arr)
    }
    private fun editorAttachMassgis(row:org.json.JSONObject,selected:org.json.JSONObject?,forceCenter:Boolean=false){
        val old=row.getJSONArray("points")
        val base=(0 until old.length()).map{old.getJSONObject(it)}.filterNot{it.optBoolean("editor_nearby_massgis")}
        val anchor=if(forceCenter)editorCenter()?.let{editorPoint("Map center",it[0],it[1])} else selected?:base.firstOrNull()
        if(anchor==null)return
        val lat=anchor.optDouble("lat");val lon=anchor.optDouble("lon")
        if(!productionValid(lat,lon))return
        val key="$lat,$lon"
        if(!forceCenter&&row.optString("editor_massgis_anchor")==key)return
        val arr=org.json.JSONArray();base.forEach{arr.put(it)}
        val nearby=runCatching{editorStore.nearbyMassgis(lat,lon)}.getOrElse{
            Toast.makeText(this,"MassGIS nearby lookup failed",Toast.LENGTH_SHORT).show();emptyList()
        }
        val linked=editorEntry?.let{e->runCatching{editorStore.linkedMassgis(e.id)}.getOrElse{emptyList()}}.orEmpty()
        for(p in (linked+nearby).distinctBy{it.id}){
            if(base.any{it.optString("label").contains("MassGIS #"+p.id+" ") || it.optString("label")=="MassGIS #"+p.id})continue
            arr.put(editorPoint(p.label+(if(linked.any{it.id==p.id})" • recorded link" else "")+" • "+p.address,p.lat,p.lon).put("editor_nearby_massgis",true).put("massgis_id",p.id))
        }
        val originalAnchor=selected?:base.firstOrNull()
        row.put("points",arr).put("editor_massgis_anchor",if(forceCenter&&originalAnchor!=null)"${originalAnchor.optDouble("lat")},${originalAnchor.optDouble("lon")}" else key)
    }
    private fun editorShow(row:org.json.JSONObject,selected:org.json.JSONObject?=null,fit:Boolean=true){
        editorDialogReturn=null;editorMapActive=false
        editorRow=row;reviewRows=org.json.JSONArray().put(row);reviewCustom=selected
        if(!android.provider.Settings.canDrawOverlays(this)){editorForeground();editorAlert("Enable this app's display-over-other-apps permission to use the map.");return}
        if(mAidlHelper?.isTaskerServiceConnected()!=true){editorForeground();editorAlert("OsmAnd is not connected. Open OsmAnd and retry View map.");return}
        editorMapActive=true;editorAttachMassgis(row,selected)
        editorInstallCallback()
        reviewMap(row,selected,fit)
    }
    private fun editorMapAll(){
        editorOrigin="all";editorEntry=null;editorCandidate=null;editorAssociation=null;editorDraft="";editorSplit=null
        val pt=(editorCenter()?.let{editorPoint("Map center",it[0],it[1])}?:org.json.JSONObject(editorAnchor().toString())).put("center_only",true)
        editorShow(editorMakeRow("TEST · All known-good locations",listOf(pt)),null,false)
    }
    private fun editorHome(){
        editorMapActive=false;editorDialogReturn=null;reviewCloseOverlay()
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
            b("Trailer parks"){editorParkList()}
            b("Stacked / coincident locations"){editorStacked()}
            b("Intentional edit queue (${editorQueueIds().size})"){editorQueueMenu()}
            b("Edit history"){val items=editorStore.history().map{raw->val j=runCatching{org.json.JSONObject(raw)}.getOrNull();NativeEditorStore.Choice(j?.optString("action").orEmpty().ifBlank{"Historical record"},raw){editorAlert(raw)}};editorChoose("History","history",items)}
            b("Undo latest editor change"){editorConfirm("Undo latest edit","Restore its verified pre-edit snapshot. Back up current test copy first."){editorAction({editorStore.undo();0L}){editorHome()}}}
            b("Export test database"){startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Oil_Route_Known_Good_Editor_TEST.sqlite"),15911)}
        }
        b("Close editor"){editorCleanup();finish()}
        setContentView(android.widget.ScrollView(this).apply{addView(panel)})
    }
    private fun editorSearch(e:NativeEditorStore.Entry)=(e.aliases+e.address+e.id.toString()+editorParks[e.id]?.name.orEmpty()).joinToString(" ")
    private fun editorList(entries:List<NativeEditorStore.Entry>,title:String,key:String){
        editorChoose(title,key,entries.map{e->NativeEditorStore.Choice(e.address+"  #"+e.id+" • "+e.aliases.size+" aliases",editorSearch(e)){editorOrigin=key;editorOpen(e.id)}})
    }
    private fun editorStacked(){
        val groups=editorEntries.groupBy{Pair(kotlin.math.round(it.lat*100000),kotlin.math.round(it.lon*100000))}
        editorList(groups.values.filter{it.size>1}.flatten(),"Coincident locations","stacked")
    }
    private fun editorParkList(){
        val choices=editorEntries.filter{!editorParks[it.id]?.name.isNullOrBlank()}.map{e->
            val park=editorParks[e.id]!!
            NativeEditorStore.Choice(e.address+" #"+e.id+" • "+park.name,editorSearch(e)){editorOrigin="parks";editorOpen(e.id)}
        }
        editorChoose("Trailer parks — known good","parks",choices,commands=listOf(
            NativeEditorStore.Choice("Park groups / MassGIS"){editorParkGroups()}
        ))
    }
    private fun editorParkGroups(){
        editorChoose("Park groups","park-groups",editorStore.parkNames.map{name->
            NativeEditorStore.Choice("$name (${editorEntries.count{editorParks[it.id]?.name==name}} known good)",name){editorParkGroup(name)}
        })
    }
    private fun editorParkGroup(name:String){
        val key="park:"+name
        editorChoose(name,key,editorEntries.filter{editorParks[it.id]?.name==name}.map{e->NativeEditorStore.Choice(e.address+" #"+e.id,editorSearch(e)){editorOrigin=key;editorOpen(e.id)}},
            commands=listOf(NativeEditorStore.Choice("Browse MassGIS (not verified)"){editorParkMassgis(name)}))
    }
    private fun editorParkMassgis(name:String){
        val points=editorStore.parkSuggestions(name)
        editorChoose("$name — MassGIS candidates, NOT known good","park-massgis:"+name,points.map{p->NativeEditorStore.Choice(p.address+" • "+p.label,p.address+" "+p.label){
            editorMapFirst=false;editorNewReturn={editorParkMassgis(name)};editorEntry=null;editorCandidate=null;editorAssociation=null;editorSplit=null;editorDraft=p.address;editorOrigin="park-massgis:"+name
            editorShow(editorMakeRow("TEST · "+p.address,listOf(editorPoint(p.label,p.lat,p.lon))),null,true)
        }})
    }
    private fun editorQueueMenu(){
        val ids=editorQueueIds()
        val items=ids.mapNotNull{id->editorEntries.firstOrNull{it.id==id}?.let{e->NativeEditorStore.Choice(e.address+" #"+id,editorSearch(e)){editorOrigin="queue";editorQueueIndex=ids.indexOf(id);editorOpen(id)}}}
        val commands=mutableListOf(NativeEditorStore.Choice("Add / remove"){editorQueuePick()})
        if(ids.isNotEmpty())commands.add(NativeEditorStore.Choice("Clear queue"){editorConfirm("Clear queue","Remove all intentional queue entries? Known-good records will not change."){editorSetQueue(emptyList());editorDialogReturn=null;editorQueueMenu()}})
        editorChoose("Intentional edit queue", "queue-menu",items,commands=commands)
    }
    private fun editorQueuePick(){
        editorChoose("Select to add / remove from queue","queue-pick",editorEntries.map{e->NativeEditorStore.Choice((if(e.id in editorQueue)"✓ " else "+ ")+e.address+" #"+e.id,editorSearch(e)){
            editorSetQueue(if(e.id in editorQueue)editorQueue.filter{it!=e.id}else editorQueue+e.id)
            // Reopen with updated checkmarks; keep the queue menu as parent.
            editorDialogReturn=null;editorQueuePick()
        }}, {editorDialogReturn=null;editorQueueMenu()})
    }
    private fun editorOpenOriginList(){
        editorDialogReturn=null
        when {
            editorOrigin=="audit"->editorAudit()
            editorOrigin=="parks"->editorParkList()
            editorOrigin=="stacked"->editorStacked()
            editorOrigin=="queue"->editorQueueMenu()
            editorOrigin.startsWith("park-massgis:")->editorParkMassgis(editorOrigin.substringAfter("park-massgis:"))
            editorOrigin.startsWith("park:")->editorParkGroup(editorOrigin.substringAfter("park:"))
            else->editorList(editorEntries,"Known-good locations","all")
        }
    }
    private fun editorAssignPark(e:NativeEditorStore.Entry){
        val current=editorParks[e.id]
        val choices=editorStore.parkNames.map{name->NativeEditorStore.Choice(name){editorConfirm("Assign park",e.address+" → "+name+"\nClassification only; coordinates and aliases are unchanged."){editorAction({editorStore.assignPark(e,name)}){editorRefresh(it)}}}}+
            listOf(NativeEditorStore.Choice("Not a park"){editorConfirm("Remove park classification",e.address){editorAction({editorStore.assignPark(e,"")}){editorRefresh(it)}}},
            NativeEditorStore.Choice("Use automatic classification"){editorConfirm("Use address / MassGIS classification",e.address){editorAction({editorStore.assignPark(e,null)}){editorRefresh(it)}}})
        editorChoose("Park: "+(current?.name?.ifBlank{"Not a park"}?:"Unclassified")+(current?.source?.let{" — "+it}?:""),"park-assign",choices)
    }
    private fun editorTarget(e:NativeEditorStore.Entry){
        val c=editorCandidate
        if(c==null){editorOpen(e.id);return}
        val row=editorRow?:return
        editorForeground()
        android.app.AlertDialog.Builder(this).setTitle(e.address+" #"+e.id)
            .setItems(arrayOf("Compare as possible alias target","Edit known-good location instead")){_,i->
                if(i==0)editorCompareTarget(e,c,row)else {editorOrigin="all";editorOpen(e.id)}
            }.setNegativeButton("Back"){_,_->editorShow(row,reviewCustom,false)}.setOnCancelListener{editorShow(row,reviewCustom,false)}.show()
    }
    private fun editorCompareTarget(e:NativeEditorStore.Entry,c:NativeEditorStore.Candidate,row:org.json.JSONObject){
        editorAssociation=e
        val pt=editorPoint("Proposed alias target #"+e.id+": "+e.address,e.lat,e.lon,"#df4040")
        editorShow(row,pt,true)
    }
    private fun editorOpen(id:Long){
        val e=editorEntries.firstOrNull{it.id==id}?:run{editorAlert("Location no longer exists");return}
        editorNewReturn=null;editorMapFirst=false;editorEntry=e;editorCandidate=null;editorAssociation=null;editorDraft=e.address;editorSplit=null
        editorShow(editorMakeRow("TEST · "+e.address+" (#"+e.id+")",listOf(editorPoint("Known good #"+e.id,e.lat,e.lon,productionKnownColor))),null,true)
    }
    private fun editorRefresh(id:Long){
        val e=editorEntries.firstOrNull{it.id==id}?:run{editorAlert("Location no longer exists");return}
        val row=editorRow
        if(editorEntry?.id!=id||row==null){editorOpen(id);return}
        val keepSelected=if(editorEntry?.lat==e.lat&&editorEntry?.lon==e.lon)reviewCustom else null
        editorEntry=e;editorDraft=e.address;editorSplit=null;editorAssociation=null
        row.put("address","TEST · "+e.address+" (#"+e.id+")").put("points",org.json.JSONArray().put(editorPoint("Known good #"+e.id,e.lat,e.lon,productionKnownColor))).remove("editor_massgis_anchor")
        editorShow(row,keepSelected,false)
    }
    private fun editorAudit(){
        val all=editorStore.candidates().filter{it.status=="pending"}
        editorChoose("Unresolved migration ("+all.size+")","audit",all.map{c->
            val e=c.evidence;NativeEditorStore.Choice(e.optString("raw_address")+" • "+e.optString("category"),e.toString()){editorOpenCandidate(c)}
        })
    }
    private fun editorOpenCandidate(c:NativeEditorStore.Candidate){
        editorOrigin="audit";editorEntry=null;editorCandidate=c;editorAssociation=null;editorSplit=null;val e=c.evidence
        editorDraft=e.optString("canonical").ifBlank{e.optString("raw_address")}
        val pts=mutableListOf<org.json.JSONObject>();e.optJSONArray("legacy_xy")?.let{if(it.length()==2&&productionValid(it.optDouble(0),it.optDouble(1)))pts.add(editorPoint("Historical saved coordinates",it.getDouble(0),it.getDouble(1),"#4285f4"))}
        e.optJSONArray("massgis")?.let{arr->for(i in 0 until arr.length()){val m=arr.optJSONObject(i)?:continue;if(productionValid(m.optDouble("lat"),m.optDouble("lon")))pts.add(editorPoint("MassGIS #"+m.optLong("id"),m.getDouble("lat"),m.getDouble("lon")))}}
        editorShow(editorMakeRow("TEST audit · "+editorDraft,pts),null,true)
    }
    private fun editorNextAudit(){
        val id=editorCandidate?.id
        val ordered=editorStore.candidates();val i=ordered.indexOfFirst{it.id==id}
        val remaining=(ordered.drop(i+1)+ordered.take((i+1).coerceAtLeast(0))).filter{it.status=="pending"}
        if(remaining.isEmpty()){editorForeground();editorHome()}else editorOpenCandidate(remaining.first())
    }
    private fun editorNew(selected:org.json.JSONObject?){
        val oldRow=editorRow;val oldCustom=reviewCustom;val oldEntry=editorEntry;val oldCandidate=editorCandidate
        val oldDraft=editorDraft;val oldAssociation=editorAssociation;val oldSplit=editorSplit;val oldOrigin=editorOrigin
        val oldActive=editorMapActive;val oldHidden=reviewHidden.toSet();val oldStack=reviewStack
        editorNewReturn={
            editorEntry=oldEntry;editorCandidate=oldCandidate;editorDraft=oldDraft;editorAssociation=oldAssociation;editorSplit=oldSplit;editorOrigin=oldOrigin;editorRow=oldRow;reviewCustom=oldCustom
            reviewHidden.clear();reviewHidden.addAll(oldHidden);reviewStack=oldStack;editorNewReturn=null
            if(oldActive&&oldRow!=null)editorShow(oldRow,oldCustom,false)else editorHome()
        }
        editorEntry=null;editorCandidate=null;editorAssociation=null;editorDraft="";editorSplit=null;editorOrigin="all"
        val row=editorMakeRow("TEST · New known-good location",emptyList());editorRow=row;reviewCustom=selected
        if(!editorMapFirst)editorAddress(selected)
    }
    private fun editorKnownNearby(lat:Double,lon:Double,radius:Double=500.0):List<NativeEditorStore.Suggestion>{
        return editorEntries.map{e->val d=FloatArray(1);android.location.Location.distanceBetween(lat,lon,e.lat,e.lon,d);NativeEditorStore.Suggestion(e.address,e.lat,e.lon,"Known good #"+e.id,-e.id,d[0])}.filter{it.distance!!<=radius}.sortedBy{it.distance}.take(30)
    }
    private fun editorAddress(selected:org.json.JSONObject?){
        editorForeground();val parent=editorDialogReturn
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(10),editorDp(10),editorDp(10),editorDp(10))}
        val input=android.widget.EditText(this).apply{hint="Start typing number, street, town or lot";setSingleLine(true);setText(editorDraft)}
        val count=android.widget.TextView(this);val list=android.widget.ListView(this)
        val adapter=android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,mutableListOf<String>());list.adapter=adapter
        panel.addView(input);panel.addView(count);panel.addView(list,android.widget.LinearLayout.LayoutParams(-1,editorDp(330)))
        fun back(){editorDialogReturn=parent;val restore=editorNewReturn;if(restore!=null){editorNewReturn=null;restore()}else editorReturn()}
        val dialog=android.app.AlertDialog.Builder(this).setTitle(if(selected!=null)"Address near selected point — edit before saving" else "Search MassGIS / known good").setView(panel).setNegativeButton("Back"){_,_->back()}.setOnCancelListener{back()}.setPositiveButton("Use entered address",null).create()
        var suggestions=emptyList<NativeEditorStore.Suggestion>();var gen=0;var chosen:NativeEditorStore.Suggestion?=null;var filling=false
        fun refresh(){
            if(filling)return
            val q=input.text.toString().trim();val g=++gen;val reverse=q.length<2 && selected!=null
            count.text=if(reverse)"Finding nearby offline addresses…" else if(q.length<2)"Type at least 2 characters" else "Searching offline…"
            if(q.length<2&&!reverse){adapter.clear();suggestions=emptyList();return}
            productionHandler.postDelayed({
                if(g!=gen||!dialog.isShowing)return@postDelayed
                val terms=q.lowercase(java.util.Locale.US).split(Regex("[^a-z0-9]+")).filter{it.isNotBlank()}
                editorWorker.execute{
                    val result=runCatching{
                        if(reverse){
                            val lat=selected!!.getDouble("lat");val lon=selected.getDouble("lon")
                            val local=editorStore.nearbyMassgis(lat,lon,500.0,60)
                            val gis=if(local.isEmpty())editorStore.nearbyMassgis(lat,lon,1500.0,30)else local
                            (gis+editorKnownNearby(lat,lon)).sortedBy{it.distance}
                        }else{
                            val known=editorEntries.filter{e->terms.all{editorSearch(e).lowercase(java.util.Locale.US).contains(it)}}.take(30).map{NativeEditorStore.Suggestion(it.address,it.lat,it.lon,"Known good #"+it.id,-it.id)}
                            known+editorStore.suggestions(q)
                        }
                    }
                    runOnUiThread{if(g!=gen||!dialog.isShowing||isDestroyed)return@runOnUiThread
                        suggestions=result.getOrElse{emptyList()};adapter.clear();adapter.addAll(suggestions.map{it.address+"\n"+it.label+(it.distance?.let{d->" • "+d.toInt()+" m"}?:"")});count.text="${suggestions.size} shown"+(if(reverse)" • nearest first; red point stays fixed" else "")+if(result.isFailure)" • Search failed" else ""
                    }
                }
            },220L)
        }
        fun use(a:String,pt:NativeEditorStore.Suggestion?){
            editorDraft=a;editorNewReturn=null
            val points=if(pt!=null)listOf(editorPoint(pt.label+" • "+pt.address,pt.lat,pt.lon,if(pt.id<0)productionKnownColor else "#f5a23a"))else if(selected!=null)listOf(org.json.JSONObject(selected.toString()).put("center_only",true))else emptyList()
            editorShow(editorMakeRow("TEST · "+a,points),selected,true)
        }
        input.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()};override fun afterTextChanged(s:android.text.Editable?){} })
        list.setOnItemClickListener{_,_,i,_->
            val p=suggestions.getOrNull(i)?:return@setOnItemClickListener
            if(p.id<0&&selected==null){dialog.dismiss();editorNewReturn=null;editorOrigin="all";editorOpen(-p.id)}
            else{chosen=p;filling=true;gen++;input.setText(p.address);input.setSelection(input.text.length);filling=false;count.text="Edit the suggested address, then choose Use entered address."}
        }
        dialog.show();dialog.getButton(-1).setOnClickListener{val a=input.text.toString().trim();if(a.isBlank()){input.error="Enter an address";return@setOnClickListener};dialog.dismiss();use(a,chosen)};refresh()
    }
    private fun editorPick(){
        editorAssociation=null;editorPickerReturn=editorDialogReturn;editorForeground()
        val row=editorRow?:editorMakeRow("TEST · New location",emptyList())
        val arr=org.json.JSONArray()
        val anchor=if(editorMapFirst)editorCenter()?.let{editorPoint("Map center",it[0],it[1])}?:editorAnchor() else reviewCustom?:row.getJSONArray("points").getJSONObject(0)
        arr.put(anchor);val pts=row.getJSONArray("points");for(i in 0 until pts.length())arr.put(pts.getJSONObject(i))
        val token=java.util.UUID.randomUUID().toString();editorPickerToken=token
        try{startActivityForResult(Intent().setClassName("com.routeviewer.maplibre","com.routeviewer.maplibre.CustomPickerActivity").putExtra("points",arr.toString()).putExtra("address",editorDraft.ifBlank{"Select new known-good location"}).putExtra("request_id",token),15912)}
        catch(e:Exception){editorPickerToken=null;editorMapFirst=false;val back=editorNewReturn;editorNewReturn=null;if(back!=null)editorDialogReturn=back;editorAlert("Custom picker unavailable: "+e.message)}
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
            editorAction({if(split!=null&&e!=null)editorStore.split(e,split,lat,lon)else if(e!=null)editorStore.relocate(e,lat,lon)else editorStore.add(name,lat,lon,c?.id)}){id->editorSplit=null;editorNewReturn=null;reviewCustom=null;if(c!=null)editorNextAudit()else editorRefresh(id)}
        }
    }
    private fun editorAliases(e:NativeEditorStore.Entry){
        val entries=mutableListOf(NativeEditorStore.Choice("Add alias"){editorText("New alias",e.address){a->editorConfirm("Add alias",a+" → #"+e.id){editorAction({editorStore.alias(e,a)}){editorRefresh(it)}}}})
        entries.add(NativeEditorStore.Choice("Rename primary (keep old as alias)"){editorText("Primary address",e.address){a->editorConfirm("Rename primary",e.address+" → "+a){editorAction({editorStore.rename(e,a)}){editorRefresh(it)}}}})
        for(a in e.aliases.filter{it!=e.address})entries.add(NativeEditorStore.Choice(a){editorChoose("Alias: "+a,"alias-actions-"+e.id+"-"+a,listOf(
            NativeEditorStore.Choice("Create new alias from this address"){editorText("New alias",a){v->editorConfirm("Add alias",v+" → #"+e.id){editorAction({editorStore.alias(e,v)}){editorRefresh(it)}}}},
            NativeEditorStore.Choice("Edit alias"){editorText("Edit alias",a){v->editorConfirm("Edit alias",a+" → "+v){editorAction({editorStore.alias(e,v,a)}){editorRefresh(it)}}}},
            NativeEditorStore.Choice("Make alias primary (keep old primary as alias)"){editorConfirm("Make alias primary",e.address+" → "+a+"\nLocation ID, coordinates and aliases are retained."){editorAction({editorStore.promoteAlias(e,a)}){editorRefresh(it)}}},
            NativeEditorStore.Choice("Remove alias"){editorConfirm("Remove alias",a){editorAction({editorStore.removeAlias(e,a)}){editorRefresh(it)}}},
            NativeEditorStore.Choice("Move alias to new location"){editorSplit=a;editorPick()}
        ))})
        editorChoose("Aliases #"+e.id,"aliases-"+e.id,entries)
    }
    private fun editorAssociate(c:NativeEditorStore.Candidate){
        val a=c.evidence.optString("raw_address")
        editorChoose("Choose existing location for alias","associate",editorEntries.map{e->NativeEditorStore.Choice(e.address+" #"+e.id,(e.aliases+e.address).joinToString(" ")){
            editorRow?.let{editorCompareTarget(e,c,it)}
        }})
    }
    private fun editorNearby(center:DoubleArray?=editorCenter()){
        val c=center?:run{editorAlert("Map center unavailable; use address search");return}
        val ranked=editorEntries.map{e->val d=FloatArray(1);android.location.Location.distanceBetween(c[0],c[1],e.lat,e.lon,d);Pair(e,d[0])}.sortedBy{it.second}.take(40)
        editorChoose("Select exact known-good location near map center","nearby",ranked.map{(e,d)->NativeEditorStore.Choice(e.address+" #"+e.id+" • "+d.toInt()+" m",(e.aliases+e.address).joinToString(" ")){editorTarget(e)}})
    }
    private fun editorInstallCallback(){
        if(editorContextEnabled)return
        val helper=mAidlHelper?:return
        helper.setContextButtonClickListener { buttonId,pointId,layerId ->
            runOnUiThread{
                if(buttonId!=15790||isDestroyed||editorBusy)return@runOnUiThread
                if(layerId==reviewLayer){
                    val points=editorProviderPoints[pointId].orEmpty()
                    if(points.size==1)editorSelectPoint(points.first())
                    else if(points.isNotEmpty())editorChoose("Choose exact MassGIS marker","massgis-stack",points.map{p->NativeEditorStore.Choice(p.optString("label")){editorSelectPoint(p)}})
                    return@runOnUiThread
                }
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
    private fun editorRegisterProviders(groups:List<List<org.json.JSONObject>>){
        try{if(editorProviderContext>=0)mAidlHelper?.removeContextMenuButtons(reviewLayer,editorProviderContext)}catch(_:Exception){}
        editorProviderContext=-1;editorProviderPoints=groups.mapIndexedNotNull{i,g->
            val orange=g.filter{it.optString("color")=="#f5a23a"}
            if(orange.isEmpty())null else "review_"+i to orange
        }.toMap()
        if(editorProviderPoints.isNotEmpty())editorProviderContext=mAidlHelper?.nativeEditorContext(reviewLayer,packageName,reviewLayer,editorProviderPoints.keys.toList(),"Select MassGIS")?:-1L
    }
    private fun editorSelectPoint(pt:org.json.JSONObject){
        val row=editorRow?:return
        editorAssociation=null
        if(editorDraft.isBlank()){
            // Selecting a provider from an all-locations map starts a new draft, never an unconditional insert.
            val picked=org.json.JSONObject(pt.toString()).put("color","#df4040").put("label","Selected: "+pt.optString("label"))
            editorMapFirst=true;editorNew(picked);editorMapFirst=false;editorAddress(picked);return
        }
        editorShow(row,org.json.JSONObject(pt.toString()).put("color","#df4040").put("label","Selected: "+pt.optString("label")),false)
    }
    private fun editorProviderList(){
        val row=editorRow?:return
        val points=reviewLivePoints(row).filter{it.optString("color")=="#f5a23a"}
        editorChoose("MassGIS candidates — select to compare","massgis-points",points.map{p->NativeEditorStore.Choice(p.optString("label")){editorSelectPoint(p)}})
    }
    private fun editorRemoveContextButtons(){
        if(editorProviderContext>=0)try{mAidlHelper?.removeContextMenuButtons(reviewLayer,editorProviderContext)}catch(_:Exception){}
        editorProviderContext=-1;editorProviderPoints=emptyMap()
    }
    private fun editorRemoveKnownContextButtons(){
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
        control("Open list"){editorOpenOriginList()}
        val orangeCount=reviewLivePoints(row).count{it.optString("color")=="#f5a23a"}
        control((if("#f5a23a" in reviewHidden)"○ MassGIS: OFF" else "● MassGIS: ON")+" ($orangeCount points)"){
            if(!reviewHidden.add("#f5a23a"))reviewHidden.remove("#f5a23a");editorShow(row,reviewCustom,false)
        }
        control("MassGIS near map center"){if(editorCenter()==null){editorAlert("Map center unavailable; open a known-good address first")}else{editorAttachMassgis(row,reviewCustom,true);reviewHidden.remove("#f5a23a");reviewMap(row,reviewCustom,false)}}
        if(orangeCount>0)control("Select MassGIS candidate ($orangeCount)"){editorProviderList()}
        val kg=control(productionKnownLabel()){productionKnownToggle(row,true)};productionKnownMapLabel=java.lang.ref.WeakReference(kg);productionKnownRefreshLabel()
        control("Select known good near map center"){editorNearby()}
        control("Search known-good / aliases"){editorList(editorEntries,"Known-good locations","all")}
        val queue=editorQueueIds()
        if(editorOrigin=="queue"&&queue.isNotEmpty()){
            val idx=(e?.id?.let{queue.indexOf(it)}?:-1).let{if(it<0)editorQueueIndex.coerceIn(0,queue.lastIndex)else it}
            if(idx>0)control("Previous in edit queue"){editorQueueIndex=idx-1;editorOpen(queue[editorQueueIndex])}
            if(idx<queue.lastIndex)control("Next in edit queue"){editorQueueIndex=idx+1;editorOpen(queue[editorQueueIndex])}
        }
        if(c!=null){control("Historical evidence / reason"){editorForeground();editorAlert(c.evidence.optString("raw_address")+"\n"+c.evidence.optString("reason")+"\n"+c.evidence.optString("category"))};control("Add as alias of existing known good"){editorAssociate(c)};control("Defer / next candidate"){val next=editorStore.candidates().filter{it.status=="pending"};val i=next.indexOfFirst{it.id==c.id};if(next.size>1)editorOpenCandidate(next[(i+1)%next.size])else editorAudit()}}
        if(e!=null){
            control(if(e.id in editorQueue)"Remove current from edit queue" else "Add current to edit queue"){editorSetQueue(if(e.id in editorQueue)editorQueue.filter{it!=e.id}else editorQueue+e.id);editorShow(row,reviewCustom,false)}
            control("Edit primary / aliases (${e.aliases.size})"){editorAliases(e)}
            control("Park: "+(editorParks[e.id]?.name?.ifBlank{"Not a park"}?:"Unclassified")){editorAssignPark(e)}
            control("Merge another known-good into #"+e.id){editorChoose("Choose source — current location retained","merge",editorEntries.filter{it.id!=e.id}.map{other->NativeEditorStore.Choice(other.address+" #"+other.id,(other.aliases+other.address).joinToString(" ")){editorConfirm("Merge locations","Keep "+e.address+" #"+e.id+"\nMerge "+other.address+" #"+other.id+"\nEvidence-bearing sources are held."){editorAction({editorStore.merge(e,other)}){editorRefresh(it)}}}})}
        }
        for(pt in reviewLivePoints(row).filterNot{it.optBoolean("editor_nearby_massgis")})control("Select: "+pt.optString("label")){editorSelectPoint(pt)}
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
            control(if(LocationViewService.isReady())"Details / Location View" else "Details / Location View (Accessibility off)"){
                val pts=reviewLivePoints(row)+(listOfNotNull(reviewCustom))
                editorChoose("Location View — choose point","location-view",pts.map{p->NativeEditorStore.Choice(p.optString("label")){
                    editorDialogReturn=null;editorForeground()
                    try{LocationViewService.open(this,p.getDouble("lat"),p.getDouble("lon"))}catch(t:Exception){editorAlert("Location View unavailable")}
                }})
            }
        }
        if(c==null&&(e!=null||editorDraft.isBlank())){
            control("Add new location from map"){editorMapFirst=true;editorNew(null);editorPick()}
            control("Add new known good by address"){editorMapFirst=false;editorNew(null)}
        }
        control("Provider marker visibility"){editorVisibility(row)}
        control(if(reviewStack)"Stacking: ON" else "Stacking: OFF"){reviewStack=!reviewStack;editorShow(row,reviewCustom,false)}
        control("Return to editor menu"){editorForeground();editorHome()}
    }
    private fun editorVisibility(row:org.json.JSONObject){
        editorForeground()
        val groups=reviewLivePoints(row).groupBy{it.getString("color")}.entries.toList()
        val states=groups.map{it.key !in reviewHidden}.toBooleanArray()
        fun back(){editorShow(row,reviewCustom,false)}
        android.app.AlertDialog.Builder(this).setTitle("Provider marker visibility")
            .setMultiChoiceItems(groups.map{(if(it.key=="#f5a23a")"MassGIS" else it.value.first().optString("label"))+" ("+it.value.size+")"}.toTypedArray(),states){_,i,checked->states[i]=checked}
            .setPositiveButton("Return to map"){_,_->for(i in groups.indices)if(states[i])reviewHidden.remove(groups[i].key)else reviewHidden.add(groups[i].key);back()}
            .setNeutralButton("Show all"){_,_->reviewHidden.clear();back()}
            .setNegativeButton("Cancel"){_,_->back()}.setOnCancelListener{back()}.show()
    }
    private fun editorActivityResult(request:Int,result:Int,data:Intent?){
        if(request==15912){
            val token=editorPickerToken;editorPickerToken=null
            if(result==RESULT_OK&&token!=null&&data!=null&&data.getStringExtra("request_id")==token){
                val lat=data.getDoubleExtra("lat",Double.NaN);val lon=data.getDoubleExtra("lon",Double.NaN)
                if(productionValid(lat,lon)){val p=editorPoint("Selected: custom location",lat,lon,"#df4040");val mapFirst=editorMapFirst;editorMapFirst=false;if(mapFirst||editorDraft.isBlank())editorAddress(p)else editorRow?.let{editorShow(it,p,false)};return}
            }
            editorMapFirst=false;editorSplit=null;val back=editorNewReturn;editorNewReturn=null;if(back!=null)back()else {editorDialogReturn=editorPickerReturn;editorReturn()};editorPickerReturn=null;return
        }
        if(result!=RESULT_OK||data?.data==null)return
        try{
            if(request==15910){val temp=java.io.File(editorStore.file.parentFile,"import.sqlite");contentResolver.openInputStream(data.data!!)?.use{input->temp.outputStream().use{out->input.copyTo(out)}}?:error("Cannot read file");editorStore.install(temp);editorReload();editorHome()}
            if(request==15911){val temp=java.io.File(cacheDir,"editor_export.sqlite");editorStore.export(temp);contentResolver.openOutputStream(data.data!!)?.use{out->temp.inputStream().use{it.copyTo(out)}}?:error("Cannot export");temp.delete();editorAlert("Test database exported")}
        }catch(e:Exception){editorAlert(e.message?:"File operation failed")}
    }
    fun editorBack(){if(editorBusy)return;if(editorMapActive||editorDialogReturn!=null)editorReturn()else editorHome()}
    fun editorCleanup(){if(!editorMode)return;productionFinished=true;productionHandler.removeCallbacksAndMessages(null);productionKnownRemove();editorRemoveContextButtons();reviewCloseOverlay();try{mAidlHelper?.removeMapLayer(reviewLayer);mAidlHelper?.removeMapLayer(reviewSelectedLayer);mAidlHelper?.refreshMap()}catch(_:Exception){};editorWorker.shutdown()}
