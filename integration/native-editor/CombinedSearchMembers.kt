    // Standalone experimental search only. Production verifier/editor and the original
    // legacy text-file test are deliberately not modified.
    private val combinedSearchPrefs get()=getSharedPreferences("combined_offline_search_v1",MODE_PRIVATE)
    private fun combinedSearchFileResult(resultCode:Int,data:android.content.Intent?){
        if(resultCode==android.app.Activity.RESULT_OK){
            val uri=data?.data
            if(uri!=null){
                try{
                    contentResolver.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    combinedSearchPrefs.edit().putString("snapshot_uri",uri.toString()).apply()
                }catch(e:Exception){
                    android.widget.Toast.makeText(this,"File permission not retained: "+e.message,android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        if(!isFinishing&&!isDestroyed)experimentalSearchDialog()
    }

    private fun experimentalSearchDialog(){
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(24,12,24,12)}
        val query=android.widget.EditText(this).apply{hint="Type an address (3+ characters)";setSingleLine(true)}
        val origin=android.widget.EditText(this).apply{hint="Latitude,longitude";setSingleLine(true)}
        val lm=getSystemService(android.content.Context.LOCATION_SERVICE) as android.location.LocationManager
        val fix=try{lm.getProviders(true).mapNotNull{lm.getLastKnownLocation(it)}.maxByOrNull{it.time}}catch(_:Exception){null}
        origin.setText(if(fix!=null && OfflineSearchRules.valid(fix.latitude,fix.longitude)) "${fix.latitude},${fix.longitude}" else "42.503,-72.331")
        panel.addView(android.widget.TextView(this).apply{text=if(fix!=null) "Search origin: last known GPS (editable)" else "Search origin: New Salem test default (editable)"})
        panel.addView(origin)
        val options=android.widget.LinearLayout(this).apply{orientation=0}
        fun option(label:String,value:String):android.widget.EditText{
            val box=android.widget.LinearLayout(this).apply{orientation=1}
            box.addView(android.widget.TextView(this).apply{text=label})
            val field=android.widget.EditText(this).apply{inputType=2;setSingleLine(true);setText(value)}
            box.addView(field);options.addView(box,android.widget.LinearLayout.LayoutParams(0,-2,1f));return field
        }
        val delay=option("Typing delay (ms)","300")
        val radius=option("OsmAnd radius (1–7)","3")
        panel.addView(options)
        val databaseStatus=android.widget.TextView(this)
        panel.addView(databaseStatus)
        val useDb=android.widget.CheckBox(this).apply{text="Include optional production database";isChecked=true}
        panel.addView(useDb)
        val buttons=android.widget.LinearLayout(this).apply{orientation=0}
        val pick=android.widget.Button(this).apply{text="Select SQLite snapshot";setAllCaps(false)}
        val defaultDb=android.widget.Button(this).apply{text="Use default file";setAllCaps(false)}
        val legacy=android.widget.Button(this).apply{text="Legacy test";setAllCaps(false)}
        for(b in listOf(pick,defaultDb,legacy))buttons.addView(b,android.widget.LinearLayout.LayoutParams(0,-2,1f))
        panel.addView(buttons)
        panel.addView(query)
        val status=android.widget.TextView(this)
        panel.addView(status)
        val results=android.widget.LinearLayout(this).apply{orientation=1}
        panel.addView(android.widget.ScrollView(this).apply{addView(results)},android.widget.LinearLayout.LayoutParams(-1,0,1f))
        val dialog=android.app.AlertDialog.Builder(this).setTitle("Combined offline address search — experimental")
            .setView(panel).setNegativeButton("Close",null).create()

        val handler=android.os.Handler(android.os.Looper.getMainLooper())
        val generation=java.util.concurrent.atomic.AtomicInteger(0)
        val closed=java.util.concurrent.atomic.AtomicBoolean(false)
        val dbWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
        val osmWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
        var pending:Runnable?=null
        var catalog:CombinedSearchCatalog.Catalog?=null
        var loadVersion=0
        var localStatus=""
        var osmStatus=""
        var knownHits=emptyList<OfflineSearchRules.Hit>()
        var gisHits=emptyList<OfflineSearchRules.Hit>()
        data class OsmHit(val label:String,val kind:String,val lat:Double,val lon:Double,val miles:Double)
        var osmHits=emptyList<OsmHit>()
        fun active(id:Int)=!closed.get() && !isFinishing && !isDestroyed && generation.get()==id
        fun textCoords(a:Double,b:Double)=java.lang.String.format(java.util.Locale.US,"%.5f,%.5f",a,b)
        fun show(label:String,detail:String,a:Double,b:Double,color:Int){
            val xy=textCoords(a,b)
            results.addView(android.widget.Button(this).apply{
                setAllCaps(false);text="$label\n$detail\n$xy";setTextColor(color)
                setOnClickListener{
                    val clip=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clip.setPrimaryClip(android.content.ClipData.newPlainText("Address coordinates",xy))
                    status.text="Copied: $xy"
                }
            })
        }
        fun render(){
            if(closed.get()||isFinishing||isDestroyed)return
            results.removeAllViews()
            status.text=listOf(localStatus,osmStatus).filter{it.isNotBlank()}.joinToString(" • ")
            for(hit in knownHits){
                val e=hit.entry
                val matched=if(OfflineSearchRules.normalize(hit.matched)!=OfflineSearchRules.normalize(e.address))"\nMatched alias: "+hit.matched else ""
                show("KNOWN GOOD — "+e.address,e.detail+matched+java.lang.String.format(java.util.Locale.US," • %.1f mi",hit.miles),e.lat,e.lon,android.graphics.Color.rgb(0,100,45))
            }
            for(hit in gisHits){
                val e=hit.entry
                show("MASSGIS — unverified\n"+e.address,e.detail+java.lang.String.format(java.util.Locale.US," • %.1f mi",hit.miles),e.lat,e.lon,android.graphics.Color.rgb(150,86,0))
            }
            for(hit in osmHits)show("OSMAND — "+hit.kind+"\n"+hit.label,java.lang.String.format(java.util.Locale.US,"%.1f mi",hit.miles),hit.lat,hit.lon,android.graphics.Color.rgb(35,74,140))
        }
        fun coords():Pair<Double,Double>?{
            val fields=origin.text.toString().split(",")
            if(fields.size!=2)return null
            val a=fields[0].trim().toDoubleOrNull()?:return null
            val b=fields[1].trim().toDoubleOrNull()?:return null
            return if(OfflineSearchRules.valid(a,b))Pair(a,b)else null
        }
        fun localSearch(id:Int,q:String,a:Double,b:Double){
            if(!active(id))return
            val snapshot=catalog
            if(!useDb.isChecked||snapshot==null){
                knownHits=emptyList();gisHits=emptyList();localStatus=if(useDb.isChecked)"SQLite unavailable/loading" else "SQLite disabled";render();return
            }
            localStatus="Searching SQLite…";render()
            dbWorker.execute{
                if(!active(id))return@execute
                val started=android.os.SystemClock.elapsedRealtime()
                val k=OfflineSearchRules.search(snapshot.known,q,a,b,15)
                val g=OfflineSearchRules.search(snapshot.gis,q,a,b,20)
                handler.post{
                    if(active(id)&&useDb.isChecked&&snapshot===catalog){
                        knownHits=k;gisHits=g
                        localStatus="${k.size} known good / ${g.size} MassGIS in ${android.os.SystemClock.elapsedRealtime()-started} ms"
                        render()
                    }
                }
            }
        }

        fun loadDatabase(){
            val version=++loadVersion
            catalog=null;knownHits=emptyList();gisHits=emptyList()
            if(!useDb.isChecked){databaseStatus.text="SQLite disabled — OsmAnd only";localStatus="SQLite disabled";render();return}
            val uriText=combinedSearchPrefs.getString("snapshot_uri",null)
            databaseStatus.text="Loading optional production database…"
            dbWorker.execute{
                var temporary:java.io.File?=null
                val outcome=runCatching{
                    val file:java.io.File
                    val description:String
                    if(uriText.isNullOrBlank()){
                        file=java.io.File("/storage/emulated/0/Oil address/Address_Redesign/Oil_Route_Production.sqlite")
                        require(file.isFile && file.canRead()){ "Default production database missing or unreadable; select an exported snapshot if desired" }
                        description=file.name+" • modified "+java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",java.util.Locale.US).format(java.util.Date(file.lastModified()))
                    }else{
                        val uri=android.net.Uri.parse(uriText)
                        val name=contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{c->if(c.moveToFirst())c.getString(0)else null}?:"Selected SQLite snapshot"
                        file=java.io.File.createTempFile("oil_search_snapshot_",".sqlite",cacheDir)
                        temporary=file
                        contentResolver.openInputStream(uri)?.use{input->
                            file.outputStream().buffered().use{out->
                                val buffer=ByteArray(65536);var total=0L
                                while(true){
                                    if(Thread.currentThread().isInterrupted)throw InterruptedException()
                                    val n=input.read(buffer);if(n<0)break
                                    total+=n;require(total<=256L*1024*1024){"Selected snapshot is too large"}
                                    out.write(buffer,0,n)
                                }
                            }
                        }?:error("Unable to open selected snapshot")
                        description=name+" • selected snapshot (read-only copy)"
                    }
                    CombinedSearchCatalog.load(file).copy(description=description)
                }
                temporary?.let{f->for(suffix in listOf("","-wal","-shm","-journal"))java.io.File(f.path+suffix).delete()}
                handler.post{
                    if(!closed.get()&&!isFinishing&&!isDestroyed&&version==loadVersion&&useDb.isChecked){
                        outcome.fold(onSuccess={c->
                            catalog=c
                            databaseStatus.text=c.description+"\n${c.known.size} Known Good • ${c.gis.size} MassGIS loaded"
                        },onFailure={e->
                            catalog=null;databaseStatus.text="SQLite unavailable — OsmAnd only\n"+(e.message?:"Unable to load database")
                        })
                        val q=query.text.toString().trim();val xy=coords()
                        if(q.length>=3&&xy!=null)localSearch(generation.get(),q,xy.first,xy.second)else render()
                    }
                }
            }
        }

        fun submit(){
            val id=generation.get()
            if(!active(id))return
            val q=query.text.toString().trim()
            if(q.length<3){localStatus="Enter at least 3 characters";osmStatus="";render();return}
            val xy=coords()
            if(xy==null){localStatus="Invalid search origin";osmStatus="";render();return}
            val (a,b)=xy
            localSearch(id,q,a,b)
            val helper=mAidlHelper
            if(helper==null||!helper.isTaskerServiceConnected()){
                osmStatus="OsmAnd not connected (SQLite results still available)";render();return
            }
            val level=(radius.text.toString().toIntOrNull()?:3).coerceIn(1,7)
            osmStatus="Searching OsmAnd…";render()
            osmWorker.execute{
                if(!active(id))return@execute
                val started=android.os.SystemClock.elapsedRealtime()
                val output=runCatching{
                    // Retain the proven AIDL address-search variants from the legacy test.
                    val parts=q.trim().split(Regex("[ ]+"))
                    val suffixes=listOf("street","st","road","rd","lane","ln","drive","dr","avenue","ave","circle","cir","way","court","ct","place","pl","terrace","ter","highway","hwy")
                    val boundary=parts.indexOfLast{it.lowercase(java.util.Locale.US).trimEnd(',', '.') in suffixes}
                    val core=if(boundary>=0)parts.take(boundary).joinToString(" ")else q
                    val street=if(boundary>=0)parts.take(boundary+1).joinToString(" ").trimEnd(',')else q
                    val streetOnly=street.replace(Regex("^[0-9]+[a-zA-Z]? +"),"")
                    val variants=listOf(q,core,street,streetOnly).filter{it.length>=3}.distinct()
                    val collected=mutableListOf<net.osmand.aidlapi.search.SearchResult>()
                    var warning=""
                    for(variant in variants){
                        if(!active(id)||Thread.currentThread().isInterrupted)throw InterruptedException()
                        val latch=java.util.concurrent.CountDownLatch(1)
                        val ref=java.util.concurrent.atomic.AtomicReference<List<net.osmand.aidlapi.search.SearchResult>?>(null)
                        val accepted=helper.experimentalAddressSearch(variant,a,b,level,100){rows->ref.set(rows);latch.countDown()}
                        if(!accepted){warning="OsmAnd rejected search";break}
                        if(!latch.await(5,java.util.concurrent.TimeUnit.SECONDS)){warning="OsmAnd callback timeout";break}
                        collected.addAll(ref.get().orEmpty())
                        val town=if(boundary>=0)parts.drop(boundary+1).joinToString(" ").lowercase(java.util.Locale.US)else ""
                        val number=parts.firstOrNull()?.takeIf{it.all{c->c.isDigit()}}
                        val wanted=core.lowercase(java.util.Locale.US).split(" ").filterNot{it.all{c->c.isDigit()}}
                        if(variant==q&&boundary<0&&collected.any{r->
                                val label=listOfNotNull(r.localName,r.localTypeName,r.alternateName).joinToString(" ").lowercase(java.util.Locale.US)
                                wanted.all{label.contains(it)}&&(number==null||r.localName==number)
                            })break
                        if(boundary>=0&&town!="north orange"&&number!=null&&collected.any{r->
                                val streetName=(r.localTypeName?:"").lowercase(java.util.Locale.US).replace(Regex("[^a-z0-9]+")," ").trim()
                                val label=listOfNotNull(r.localName,r.localTypeName,r.alternateName).joinToString(" ").lowercase(java.util.Locale.US)
                                r.localName==number&&streetName.startsWith(wanted.joinToString(" ")+" ")&&(town.isEmpty()||label.endsWith(town))
                            })break
                    }
                    val words=OfflineSearchRules.normalize(q).split(" ").filter{it.isNotBlank()}
                    val normSuffixes=suffixes.map{OfflineSearchRules.normalize(it)}.distinct()
                    val end=words.indexOfLast{it in normSuffixes}
                    val town=if(end>=0)words.drop(end+1).joinToString(" ")else ""
                    val streetWords=(if(end>=0)words.take(end)else words).filterNot{it.all{c->c.isDigit()}}
                    val number=words.firstOrNull{it.all{c->c.isDigit()}}
                    fun dist(r:net.osmand.aidlapi.search.SearchResult)=OfflineSearchRules.miles(a,b,r.latitude,r.longitude)
                    fun full(r:net.osmand.aidlapi.search.SearchResult)=OfflineSearchRules.normalize(listOfNotNull(r.localName,r.localTypeName,r.alternateName).joinToString(" "))
                    fun relevant(r:net.osmand.aidlapi.search.SearchResult):Boolean{
                        val f=full(r);val tokens=f.split(" ")
                        return streetWords.all{w->tokens.any{it==w||(w.length>=3&&it.startsWith(w))}}&&
                            (town.isEmpty()||f.endsWith(town)||f.contains(" $town ")||(town=="north orange"&&f.endsWith(" orange")&&f.contains("main street")))
                    }
                    fun score(r:net.osmand.aidlapi.search.SearchResult):Double{
                        val tokens=full(r).split(" ");val name=OfflineSearchRules.normalize(r.localName?:"")
                        val matched=words.count{w->tokens.any{it==w||(w.length>=3&&it.startsWith(w))}}
                        val missing=words.count{w->w !in normSuffixes&&tokens.none{it==w||(w.length>=3&&it.startsWith(w))}}
                        val streetExact=streetWords.joinToString(" ")
                        val bonus=if(streetExact.isNotBlank()&&OfflineSearchRules.normalize(r.localTypeName?:"").startsWith(streetExact+" "))180.0 else 0.0
                        return bonus+matched*35.0-missing*65.0+(if(number!=null&&name==number)100.0 else if(number!=null)-100.0 else 0.0)-kotlin.math.min(dist(r),200.0)
                    }
                    val unique=collected.distinctBy{"${it.localName}|${it.localTypeName}|${it.latitude}|${it.longitude}"}
                    val shown=unique.filter{OfflineSearchRules.valid(it.latitude,it.longitude)&&relevant(it)}
                        .sortedByDescending{score(it)}.take(15).map{r->
                            val label=listOfNotNull(r.localName,r.localTypeName,r.alternateName).filter{it.isNotBlank()}.distinct().joinToString(" — ")
                            val kind=if((r.localName?:"").matches(Regex("[0-9]+[a-zA-Z]?")))"house number — unverified"
                                else if((r.localTypeName?:"").lowercase() in listOf("town","city","village","hamlet"))"locality"
                                else if(number!=null)"street only — house number not confirmed" else "street / other"
                            OsmHit(label,kind,r.latitude,r.longitude,dist(r))
                        }
                    Pair(shown,if(warning.isNotEmpty())warning else "${shown.size} OsmAnd / ${unique.size} candidates in ${android.os.SystemClock.elapsedRealtime()-started} ms")
                }
                handler.post{
                    if(active(id)){
                        output.fold(onSuccess={osmHits=it.first;osmStatus=it.second},onFailure={osmHits=emptyList();osmStatus="OsmAnd search unavailable"})
                        render()
                    }
                }
            }
        }
        fun changed(){
            generation.incrementAndGet()
            pending?.let{handler.removeCallbacks(it)}
            knownHits=emptyList();gisHits=emptyList();osmHits=emptyList();localStatus="Waiting for typing…";osmStatus="";render()
            val task=Runnable{submit()};pending=task
            handler.postDelayed(task,(delay.text.toString().toLongOrNull()?:300L).coerceIn(100L,2000L))
        }
        val watcher=object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){changed()}
            override fun afterTextChanged(s:android.text.Editable?){}
        }
        for(field in listOf(query,origin,delay,radius))field.addTextChangedListener(watcher)
        useDb.setOnCheckedChangeListener{_,_->loadDatabase();changed()}
        pick.setOnClickListener{
            dialog.dismiss()
            startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(android.content.Intent.CATEGORY_OPENABLE)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),1561)
        }
        defaultDb.setOnClickListener{
            combinedSearchPrefs.edit().remove("snapshot_uri").apply();loadDatabase();changed()
        }
        legacy.setOnClickListener{dialog.dismiss();legacyTextExperimentalSearchDialog()}
        dialog.setOnDismissListener{
            closed.set(true);generation.incrementAndGet();handler.removeCallbacksAndMessages(null)
            dbWorker.shutdownNow();osmWorker.shutdownNow()
        }
        dialog.show()
        dialog.window?.setLayout(-1,(resources.displayMetrics.heightPixels*0.85).toInt())
        databaseStatus.text="Checking database…";localStatus="Enter at least 3 characters";render();loadDatabase()
    }
