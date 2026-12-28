    // Read-only map browsing, kept separate from original Tasker evidence and guarded writes.
    private data class BrowseChoice(val label:String,val search:String=label,val action:()->Unit)
    private var productionBrowseNames=emptyMap<Long,NativeEditorStore.Suggestion>()
    private var productionBrowseLookedUp=emptySet<Long>()
    private var productionBrowseKnownReturn:(()->Unit)?=null
    private var productionBrowseExtra=emptyList<org.json.JSONObject>()
    private var productionBrowseRange:Double?=null
    private var productionBrowseVisible=false
    private var productionBrowseRangeCenter:DoubleArray?=null
    private val productionBrowsePreferences get()=getSharedPreferences("production_verifier_browse",MODE_PRIVATE)
    private val productionBrowseCanRead get()=productionMode&&!productionHistorical&&productionCanEditDatabase
    private fun productionBrowseActive(row:org.json.JSONObject)=productionMode&&!productionFinished&&!isFinishing&&!isDestroyed&&row===productionRow&&productionEditorToken==null&&!productionEditorTransition
    private fun productionBrowseAvailable(row:org.json.JSONObject)=productionBrowseActive(row)&&
        !productionContextBusy&&productionContextPreview==null&&productionContextPicker==null&&pickerRow==null&&
        !productionTicketBusy&&!productionSearchBusy&&productionReasonDialog==null
    private fun productionBrowseIsGis(p:org.json.JSONObject)=p.optString("label").startsWith("MassGIS ",true)
    private fun productionBrowseGisId(p:org.json.JSONObject):Long=p.optLong("massgis_id",0).takeIf{it>0}
        ?:VerifierBrowseRules.massgisId(p.optString("label"))
    private fun productionBrowseDistance(lat:Double,lon:Double,pt:org.json.JSONObject):Float{
        val d=FloatArray(1)
        android.location.Location.distanceBetween(lat,lon,pt.getDouble("lat"),pt.getDouble("lon"),d)
        return d[0]
    }
    private fun productionBrowseCoords(pt:org.json.JSONObject)=String.format(java.util.Locale.US,"%.5f, %.5f",pt.getDouble("lat"),pt.getDouble("lon"))
    private fun productionBrowseRaw(row:org.json.JSONObject):List<org.json.JSONObject>{
        val a=row.getJSONArray("points")
        return (0 until a.length()).map{a.getJSONObject(it)}.filterNot{it.optBoolean("center_only")}
    }
    private fun productionBrowseDecorate(raw:List<org.json.JSONObject>):List<org.json.JSONObject>{
        val base=raw.map{p->
            val id=productionBrowseGisId(p)
            val v=productionBrowseNames[id]
            // The row retains its original label, evidence ID and exact coordinates. The database
            // provides only display text when the ID and its coordinate agree to rounding precision.
            if(productionBrowseIsGis(p)&&v!=null&&VerifierBrowseRules.sameRecord(id,v.id,p.getDouble("lat"),p.getDouble("lon"),v.lat,v.lon)){
                org.json.JSONObject(p.toString()).put("production_original_label",p.optString("label"))
                    .put("production_address",v.address).put("massgis_id",id)
                    .put("production_provider_detail",v.label)
                    .put("label","MassGIS "+v.address+" • "+v.label.removePrefix("MassGIS "))
            }else p
        }
        return base+productionBrowseExtra.filter{extra->
            base.none{p->productionBrowseIsGis(p)&&productionBrowseGisId(p)==productionBrowseGisId(extra)&&
                productionBrowseDistance(extra.getDouble("lat"),extra.getDouble("lon"),p)<=2f}
        }
    }
    private fun productionBrowseLabel(pt:org.json.JSONObject):String{
        val a=pt.optString("production_address")
        val original=pt.optString("production_original_label",pt.optString("label"))
        return if(a.isNotBlank())a+"\n"+pt.optString("production_provider_detail",original) else if(productionBrowseIsGis(pt))original+" — address unavailable" else original
    }
    private fun productionBrowseCenter():DoubleArray?=runCatching{mAidlHelper?.nativeEditorMapCenter()}
        .getOrNull()?.takeIf{it.size>=2&&productionValid(it[0],it[1])}
    private fun productionBrowseBack(row:org.json.JSONObject,fromMap:Boolean){
        if(!productionBrowseActive(row))return
        productionContextCloseDialog()
        if(fromMap)reviewMap(row,reviewCustom,false)else productionPanel(row)
    }
    private fun productionBrowseShow(row:org.json.JSONObject,b:android.app.AlertDialog.Builder,back:()->Unit){
        if(!productionBrowseActive(row))return
        productionContextCloseDialog()
        val dialog=b.create()
        productionContextDialog=dialog
        dialog.setOnDismissListener{if(productionContextDialog===dialog)productionContextDialog=null}
        dialog.setOnCancelListener{if(productionBrowseActive(row))back()}
        dialog.show()
    }
    private fun productionBrowseList(row:org.json.JSONObject,title:String,items:List<BrowseChoice>,back:()->Unit,hint:String="Filter by address, lot, alias or ID",description:String=""){
        if(!productionBrowseAvailable(row))return
        productionForeground()
        productionContextCloseDialog()
        val layout=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(12),editorDp(8),editorDp(12),editorDp(8))}
        if(description.isNotBlank())layout.addView(android.widget.TextView(this).apply{text=description;setPadding(0,0,0,editorDp(8))})
        val input=android.widget.EditText(this).apply{this.hint=hint;setSingleLine(true)}
        val count=android.widget.TextView(this)
        val list=android.widget.ListView(this)
        val adapter=android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,mutableListOf<String>())
        list.adapter=adapter
        layout.addView(input);layout.addView(count)
        // Bounded scrollable list, rather than thousands of overlay buttons.
        layout.addView(list,android.widget.LinearLayout.LayoutParams(-1,editorDp(330)))
        var shown=items
        fun refresh(){
            val terms=input.text.toString().trim().lowercase(java.util.Locale.US).split(Regex("\\s+")).filter{it.isNotBlank()}
            shown=items.filter{v->val hay=(v.label+" "+v.search).lowercase(java.util.Locale.US);terms.all{hay.contains(it)}}
            count.text=if(shown.isEmpty())"No matching locations" else "${shown.size} / ${items.size}"
            adapter.setNotifyOnChange(false);adapter.clear();adapter.addAll(shown.map{it.label});adapter.notifyDataSetChanged();list.setSelection(0)
        }
        val b=android.app.AlertDialog.Builder(this).setTitle(title).setView(layout).setNegativeButton("Back"){_,_->back()}
        productionBrowseShow(row,b,back)
        val dialog=productionContextDialog as? android.app.AlertDialog?:return
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        input.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()}
            override fun afterTextChanged(s:android.text.Editable?){}
        })
        list.setOnItemClickListener{_,_,i,_->shown.getOrNull(i)?.let{choice->
            productionContextCloseDialog()
            if(productionBrowseAvailable(row))choice.action()
        }}
        refresh()
    }
    private fun productionBrowseMessage(row:org.json.JSONObject,title:String,message:String,back:()->Unit){
        productionBrowseShow(row,android.app.AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("Back"){_,_->back()},back)
    }
    private fun <T> productionBrowseRead(row:org.json.JSONObject,title:String,work:()->T,back:()->Unit,done:(T)->Unit){
        if(!productionBrowseAvailable(row))return
        productionContextCloseDialog()
        productionContextBusy=true
        // Close the old overlay first so no stale approval or linked editor launch can race a read.
        productionForeground();productionPanel(row)
        val wait=android.app.ProgressDialog.show(this,title,"Loading…",true,false)
        productionContextDialog=wait
        Thread{
            val result=runCatching{work()}
            runOnUiThread{
                runCatching{wait.dismiss()}
                if(productionContextDialog===wait)productionContextDialog=null
                productionContextBusy=false
                if(!productionBrowseActive(row))return@runOnUiThread
                result.fold({done(it)},{e->productionBrowseMessage(row,title,e.message?:"Lookup unavailable",back)})
            }
        }.start()
    }
    private fun productionBrowseResolve(row:org.json.JSONObject,fromMap:Boolean,done:()->Unit){
        val ids=productionBrowseRaw(row).filter{productionBrowseIsGis(it)}.map{productionBrowseGisId(it)}.filter{it>0}.toSet()
        val missing=ids-productionBrowseLookedUp-productionBrowseNames.keys
        if(!productionBrowseCanRead||missing.isEmpty()){done();return}
        productionBrowseRead(row,"Reading MassGIS address names",{runCatching{productionContextStore.massgisPoints(missing)}}, {productionBrowseBack(row,fromMap)}){result->
            result.onSuccess{names->productionBrowseLookedUp=productionBrowseLookedUp+missing;productionBrowseNames=productionBrowseNames+names.associateBy{it.id}}
                .onFailure{Toast.makeText(this,"MassGIS address lookup unavailable; original coordinates retained",Toast.LENGTH_LONG).show()}
            done()
        }
    }
    private fun productionBrowseFocus(row:org.json.JSONObject,pt:org.json.JSONObject){
        productionContextCloseDialog()
        val color=pt.optString("color")
        if(color==productionKnownColor&&productionKnownPoints!=null){productionKnownEnabled=true;productionKnownState="ready"}
        reviewHidden.remove(color)
        reviewMap(row,reviewCustom,false)
        val overlay=reviewOverlay
        val lat=pt.getDouble("lat");val lon=pt.getDouble("lon")
        if(overlay!=null)productionHandler.postDelayed({
            if(productionBrowseAvailable(row)&&reviewOverlay===overlay&&productionContextDialog==null)
                runCatching{mAidlHelper?.setMapLocation(lat,lon,19,0f,true);mAidlHelper?.refreshMap()}
        },1200L)
    }
    private fun productionBrowseSelect(row:org.json.JSONObject,pt:org.json.JSONObject){
        if(!productionBrowseAvailable(row))return
        val lat=pt.optDouble("lat");val lon=pt.optDouble("lon")
        if(!productionValid(lat,lon)){Toast.makeText(this,"Outside office service region; not approved",Toast.LENGTH_LONG).show();return}
        productionContextCloseDialog();productionMapRequested=true
        val source=pt.optString("production_original_label",pt.getString("label"))
        val candidate=org.json.JSONObject(pt.toString()).apply{remove("marker_number");put("source_label",source);put("label","Selected: "+pt.getString("label"));put("color","#df4040")}
        reviewMap(row,candidate,false,focusSelected=true)
    }
    private fun productionBrowsePoint(row:org.json.JSONObject,pt:org.json.JSONObject,fromMap:Boolean,back:()->Unit){
        if(!productionBrowseAvailable(row))return
        val id=pt.optLong("location_id",0)
        if(id>0){
            val known=productionKnownPoints?.firstOrNull{it.id==id}
            if(known!=null){productionKnownDetails(row,known,fromMap);return}
        }
        productionBrowseList(row,"Location details",listOf(
            BrowseChoice("Preview selection — red marker"){productionBrowseSelect(row,pt)},
            BrowseChoice("View on map"){productionBrowseFocus(row,pt)},
            BrowseChoice("Location View"){productionContextCloseDialog();productionLocationView(row,pt,fromMap)}
        ),back,description=productionBrowseLabel(pt)+"\n"+productionBrowseCoords(pt)+"\nCandidate only — approval remains a separate step.")
    }
    private fun productionBrowseProviderList(row:org.json.JSONObject,fromMap:Boolean,gisOnly:Boolean=false,locationView:Boolean=false,subset:List<org.json.JSONObject>?=null){
        if(!productionBrowseAvailable(row))return
        val center=productionBrowseCenter()
        productionBrowseResolve(row,fromMap){
            val points=if(subset!=null){
                // The click is bound to exact rendered point IDs; enrich the captured set only.
                val all=reviewLivePoints(row)
                subset.map{p->all.firstOrNull{it.optDouble("lat")==p.optDouble("lat")&&it.optDouble("lon")==p.optDouble("lon")&&
                    (it.optString("production_original_label",it.optString("label"))==p.optString("production_original_label",p.optString("label")))}?:p}
            }else if(gisOnly)reviewLivePoints(row).filter{productionBrowseIsGis(it)}
            else reviewLivePoints(row).filterNot{productionBrowseIsGis(it)||(!locationView&&it.optString("color") in reviewHidden)}
            val sorted=if(center!=null)points.sortedBy{productionBrowseDistance(center[0],center[1],it)}else points
            val back={productionBrowseBack(row,fromMap)}
            val reopen={productionBrowseProviderList(row,fromMap,gisOnly,locationView,subset)}
            val items=sorted.map{pt->
                val d=if(center!=null)" • ${productionBrowseDistance(center[0],center[1],pt).toInt()} m" else ""
                BrowseChoice(productionBrowseLabel(pt)+d+"\n"+productionBrowseCoords(pt),pt.optString("label")){
                    if(locationView)productionBrowsePoint(row,pt,fromMap,reopen)
                    else productionBrowseSelect(row,pt)
                }
            }.toMutableList()
            if(!gisOnly&&subset==null&&!locationView){
                if(reviewLivePoints(row).any{productionBrowseIsGis(it)})items.add(BrowseChoice("MassGIS candidates — view address list"){productionBrowseProviderList(row,fromMap,true)})
                if(productionKnownPoints!=null)items.add(BrowseChoice("Nearby known-good locations"){productionKnownNearbyDialog(row,fromMap)})
                items.add(BrowseChoice("Custom coordinates"){productionPasteCoordinates(row)})
            }
            productionBrowseList(row,when{locationView->"Location View — choose point";gisOnly->"MassGIS candidates — select to compare";subset!=null->"Choose exact marker";else->"Choose delivery location"},items,back,
                description=if(gisOnly)"Addresses, point types, site/lot, ID and distance from map center. These are not verified delivery locations." else "")
        }
    }
    private fun productionBrowseKnownList(row:org.json.JSONObject,fromMap:Boolean,all:Boolean,ids:Set<Long>?=null){
        if(!productionBrowseAvailable(row))return
        val center=productionBrowseCenter()
        if(!all&&ids==null&&center==null){
            productionBrowseMessage(row,"Nearby known-good locations","Map center unavailable. Use the ticket's nearby list or search known-good / aliases."){productionBrowseBack(row,fromMap)}
            return
        }
        val refs=productionKnownPoints.orEmpty().filter{ids==null||it.id in ids}
        val ranked=if(center==null)refs.map{it to Float.NaN}.sortedBy{it.first.address}
            else refs.map{p->p to productionBrowseDistance(center[0],center[1],productionKnownJson(p))}.sortedBy{it.second}
        val selected=if(all||ids!=null)ranked else ranked.take(40)
        productionBrowseList(row,if(ids!=null)"Stacked marker — choose exact location" else if(all)"Search known-good / aliases" else "Select exact known-good location near map center",
            selected.map{(p,d)->BrowseChoice(p.address+" (#"+p.id+")"+(if(d.isFinite())" • ${d.toInt()} m" else "")+" • ${p.aliases.size} aliases",p.aliases.joinToString(" ")+" "+p.address){productionBrowseKnownReturn={productionBrowseKnownList(row,fromMap,all,ids)};productionKnownDetails(row,p,fromMap)}},
            {productionBrowseBack(row,fromMap)},description=if(!all&&ids==null)"40 nearest verified records to the current map center. Select a location for aliases, details and management." else "")
    }
    private fun productionBrowseRangeMenu(row:org.json.JSONObject,fromMap:Boolean){
        if(!productionBrowseCanRead)return
        val wm=getSystemService(WINDOW_SERVICE) as android.view.WindowManager
        val dm=android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val dpi=(dm.xdpi.toDouble()+dm.ydpi.toDouble())/2
        productionBrowseRead(row,"Reading OsmAnd map scale",{
            val a=productionBrowseCenter()
            val raw=mAidlHelper?.nativeEditorMapScale()?:"Widget API unavailable"
            val b=productionBrowseCenter()
            val stable=a!=null&&b!=null&&kotlin.math.abs(a[0]-b[0])<0.00002&&kotlin.math.abs(a[1]-b[1])<0.00002
            Triple(if(stable)b else null,raw,NativeEditorUiRules.mapRadius(NativeEditorUiRules.parseScale(raw),dpi,dm.widthPixels,dm.heightPixels))
        },{productionBrowseBack(row,fromMap)}){reading->
            val center=reading.first
            val radius=reading.third
            val valid=center!=null&&radius.isFinite()&&radius in 1.0..100000.0
            val back={productionBrowseBack(row,fromMap)}
            val diag="OsmAnd widget: "+reading.second+"\n"+dm.widthPixels+" × "+dm.heightPixels+" px; "+String.format(java.util.Locale.US,"%.1f",dpi)+" dpi\n"+
                (if(center==null)"Map center unavailable or moved. Return to the map and retry." else if(!valid)"Enable the development Zoom level widget in Map scale (1 : …) mode, or choose a fixed radius." else "Estimated coverage radius: ${radius.toInt()} m")
            fun load(r:Double,visible:Boolean){
                if(center==null){productionBrowseMessage(row,"MassGIS range",diag,back);return}
                productionBrowseLoadArea(row,fromMap,center,r,visible)
            }
            val items=mutableListOf(BrowseChoice("Entire visible map area — "+if(valid)"≈ ${radius.toInt()} m coverage" else "scale unavailable"){if(valid)load(radius,true)else productionBrowseMessage(row,"Map scale",diag,back)})
            for(r in listOf(120,250,500,1000,2000,5000))items.add(BrowseChoice("$r m"+if(productionBrowsePreferences.getInt("radius",120)==r)" (default fixed range)" else ""){load(r.toDouble(),false)})
            items.add(BrowseChoice("Live map scale diagnostic"){productionBrowseMessage(row,"Map scale",diag,back)})
            if(productionBrowseExtra.isNotEmpty())items.add(BrowseChoice("Clear area references — keep ticket candidates"){productionBrowseExtra=emptyList();productionBrowseRange=null;productionBrowseRangeCenter=null;productionBrowseBack(row,fromMap)})
            productionBrowseList(row,"MassGIS near map center / range",items,back,description="Load offline MassGIS addresses around the map center; the original ticket evidence is kept unchanged.")
        }
    }
    private fun productionBrowseLoadArea(row:org.json.JSONObject,fromMap:Boolean,center:DoubleArray,radius:Double,visible:Boolean,showList:Boolean=false){
        productionBrowseRead(row,"Loading nearby MassGIS addresses",{productionContextStore.mapAreaMassgis(center[0],center[1],radius)}, {productionBrowseBack(row,fromMap)}){points->
            productionBrowseRange=radius;productionBrowseVisible=visible;productionBrowseRangeCenter=center.copyOf()
            if(!visible)productionBrowsePreferences.edit().putInt("radius",radius.toInt()).apply()
            // Never append area points to the original ticket's evidence array.
            productionBrowseNames=productionBrowseNames+points.associateBy{it.id}
            val color=productionBrowseRaw(row).firstOrNull{productionBrowseIsGis(it)}?.optString("color")?:"#F29B38"
            productionBrowseExtra=points.map{p->
                org.json.JSONObject().put("label","MassGIS "+p.address+" • "+p.label.removePrefix("MassGIS "))
                    .put("production_original_label",p.label).put("production_address",p.address).put("production_provider_detail",p.label).put("massgis_id",p.id)
                    .put("lat",p.lat).put("lon",p.lon).put("color",color).put("production_area_only",true)
            }
            reviewHidden.removeAll(reviewLivePoints(row).filter{productionBrowseIsGis(it)}.map{it.optString("color")}.toSet())
            productionContextCloseDialog()
            Toast.makeText(this,"${points.size} MassGIS records in ${radius.toInt()} m",Toast.LENGTH_SHORT).show()
            if(showList){
                val ids=points.map{it.id}.toSet()
                val nearby=reviewLivePoints(row).filter{productionBrowseIsGis(it)&&productionBrowseGisId(it) in ids&&productionBrowseDistance(center[0],center[1],it)<=radius}
                productionBrowseProviderList(row,fromMap,true,subset=nearby)
            }else reviewMap(row,reviewCustom,false)
        }
    }
    private fun productionBrowseNearbyGis(row:org.json.JSONObject,fromMap:Boolean){
        val center=productionBrowseCenter()
        if(center==null){productionBrowseMessage(row,"Nearby MassGIS addresses","Map center unavailable. Open the map or choose the ticket's MassGIS candidates."){productionBrowseBack(row,fromMap)};return}
        productionBrowseLoadArea(row,fromMap,center,productionBrowsePreferences.getInt("radius",120).toDouble(),false,true)
    }
    private fun productionBrowseMapOptions(row:org.json.JSONObject,fromMap:Boolean){
        val back={productionBrowseBack(row,fromMap)}
        productionBrowseList(row,"Map options",listOf(
            BrowseChoice("Show all markers"){reviewHidden.clear();if(productionKnownPoints!=null){productionKnownEnabled=true;productionKnownState="ready"};reviewMap(row,reviewCustom,false)},
            BrowseChoice("Fit markers"){reviewMap(row,reviewCustom,true)},
            BrowseChoice("Provider marker visibility"){productionMarkerVisibility(row)},
            BrowseChoice(if(reviewStack)"Stacking: ON — tap to turn OFF" else "Stacking: OFF — tap to turn ON"){reviewStack=!reviewStack;reviewMap(row,reviewCustom,false)},
            BrowseChoice("Review settings — nearby and stacking distances"){productionBrowseSettings(row,fromMap)},
            BrowseChoice("Refresh map"){productionBrowseRefresh(row,fromMap)},
            BrowseChoice("Paste coordinates"){productionPasteCoordinates(row)},
            BrowseChoice("Custom location / map"){reviewPicker(row)}
        ),back)
    }
    private fun productionBrowseRefresh(row:org.json.JSONObject,fromMap:Boolean){
        val r=productionBrowseRange
        if(r==null||!productionBrowseCanRead){reviewMap(row,reviewCustom,false);return}
        if(productionBrowseVisible){productionBrowseRangeMenu(row,fromMap);return}
        val c=productionBrowseCenter()
        if(c==null){productionBrowseRangeMenu(row,fromMap);return}
        productionBrowseLoadArea(row,fromMap,c,r,false)
    }
    private fun productionBrowseSettings(row:org.json.JSONObject,fromMap:Boolean){
        val back={productionBrowseMapOptions(row,fromMap)}
        val panel=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(16),editorDp(10),editorDp(16),editorDp(10))}
        val fields=listOf(Triple("nearby_m","Nearby known-good radius",30f),Triple("stack_m","Marker stacking distance",5f)).map{(key,label,default)->
            panel.addView(android.widget.TextView(this).apply{text="$label (m)"})
            android.widget.EditText(this).apply{inputType=8194;setText(reviewDistance(key,default).toString());panel.addView(this)}
        }
        productionBrowseShow(row,android.app.AlertDialog.Builder(this).setTitle("Review settings").setView(panel)
            .setMessage("Display-only preferences. Production verification thresholds are unchanged.").setNegativeButton("Cancel"){_,_->back()}.setPositiveButton("Save",null),back)
        val d=productionContextDialog as? android.app.AlertDialog?:return
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val values=fields.map{it.text.toString().toFloatOrNull()}
            if(values.any{it==null||!it.isFinite()||it !in 0f..1000f}){fields.last().error="Enter distances from 0 to 1000 m";return@setOnClickListener}
            reviewPrefs().edit().putFloat("nearby_m",values[0]!!).putFloat("stack_m",values[1]!!).apply()
            productionContextCloseDialog();reviewMap(row,reviewCustom,false)
        }
    }
    private fun productionBrowseReturnKnown(row:org.json.JSONObject,fromMap:Boolean){
        val back=productionBrowseKnownReturn
        if(back!=null)back()else productionKnownNearbyDialog(row,fromMap)
    }
    private fun productionBrowseDiagnostics(row:org.json.JSONObject,fromMap:Boolean){
        productionBrowseResolve(row,fromMap){
            productionForeground()
            val back={productionBrowseBack(row,fromMap)}
            val view=android.widget.TextView(this).apply{text=reviewDiagnostics(row);setPadding(editorDp(16),editorDp(8),editorDp(16),editorDp(8))}
            productionBrowseShow(row,android.app.AlertDialog.Builder(this).setTitle("Provider distances / diagnostics")
                .setView(android.widget.ScrollView(this).apply{addView(view)}).setPositiveButton("Return"){_,_->back()},back)
        }
    }
    private fun productionBrowseDetailsMenu(row:org.json.JSONObject,fromMap:Boolean){
        val items=mutableListOf(
            BrowseChoice("Provider details / Location View"){productionBrowseProviderList(row,fromMap,locationView=true)},
            BrowseChoice("MassGIS addresses / Location View"){productionBrowseProviderList(row,fromMap,gisOnly=true,locationView=true)},
            BrowseChoice("Nearby known-good details / aliases"){productionKnownNearbyDialog(row,fromMap)},
            BrowseChoice("Search known-good / aliases"){productionBrowseKnownList(row,fromMap,true)},
            BrowseChoice("Provider distances / diagnostics"){productionBrowseDiagnostics(row,fromMap)}
        )
        reviewCustom?.let{pt->items.add(0,BrowseChoice("Location View: selected"){productionLocationView(row,pt,fromMap)})}
        productionBrowseList(row,"Details / Location View",items,{productionBrowseBack(row,fromMap)})
    }

    // Reuse the editor's proven OsmAnd map-context API, but with verifier-owned IDs and
    // generation-specific provider point IDs. An old click can never address a redrawn index.
    private var productionBrowseRenderGeneration=0L
    private var productionBrowseProviderContext=-1L
    private var productionBrowseProviderMarkers=emptyMap<String,List<org.json.JSONObject>>()
    private val productionBrowseKnownContexts=mutableMapOf<String,Long>()
    private val productionBrowseKnownMarkers=mutableMapOf<String,Map<String,List<Long>>>()
    private fun productionBrowseRenderId(i:Int)="review_"+productionBrowseRenderGeneration+"_"+i
    private fun productionBrowseRemoveProvider(){
        if(productionBrowseProviderContext>=0)runCatching{mAidlHelper?.removeContextMenuButtons(reviewLayer,productionBrowseProviderContext)}
        productionBrowseProviderContext=-1;productionBrowseProviderMarkers=emptyMap()
        productionBrowseRenderGeneration++
    }
    private fun productionBrowseRemoveKnown(){
        for((layer,id) in productionBrowseKnownContexts)runCatching{mAidlHelper?.removeContextMenuButtons(layer,id)}
        productionBrowseKnownContexts.clear();productionBrowseKnownMarkers.clear()
    }
    private fun productionBrowseInstallCallback(){
        val helper=mAidlHelper?:return
        helper.setContextButtonClickListener{buttonId,pointId,layerId->
            runOnUiThread{
                val row=productionRow?:return@runOnUiThread
                if(buttonId!=15790||!productionBrowseAvailable(row)||productionContextDialog!=null||reviewOverlay==null)return@runOnUiThread
                if(layerId==reviewLayer){
                    val pts=productionBrowseProviderMarkers[pointId].orEmpty()
                    if(pts.isNotEmpty())productionBrowseProviderList(row,true,subset=pts)
                    return@runOnUiThread
                }
                val ids=productionBrowseKnownMarkers[layerId]?.get(pointId)?.toSet()?:return@runOnUiThread
                if(ids.size==1){
                    val point=productionKnownPoints?.firstOrNull{it.id in ids}?:return@runOnUiThread
                    productionBrowseKnownReturn={productionBrowseKnownList(row,true,false,ids)}
                    productionForeground();productionKnownDetails(row,point,true)
                }else productionBrowseKnownList(row,true,false,ids)
            }
        }
    }
    private fun productionBrowseRegisterProviders(groups:List<List<org.json.JSONObject>>){
        if(!productionMode||productionContextPreview!=null||productionContextBusy||productionHistorical)return
        productionBrowseInstallCallback()
        productionBrowseProviderMarkers=groups.mapIndexedNotNull{i,g->
            val pts=g.filter{it.optString("color")!="#df4040"}
            if(pts.isEmpty())null else productionBrowseRenderId(i) to pts
        }.toMap()
        if(productionBrowseProviderMarkers.isNotEmpty())
            productionBrowseProviderContext=mAidlHelper?.nativeEditorContext(reviewLayer,packageName,reviewLayer,productionBrowseProviderMarkers.keys.toList(),"Choose delivery candidate")?:-1L
    }
    private fun productionBrowseRegisterKnown(layer:String,batch:KnownGoodReferenceSnapshot.Batch){
        if(!productionMode||productionHistorical||productionContextPreview!=null)return
        productionBrowseInstallCallback()
        val points=batch.groups.associate{g->"kg_"+g.first().id to g.points.map{it.id}}
        val id=mAidlHelper?.nativeEditorContext(layer,packageName,layer,points.keys.toList(),"Manage known good")?:-1L
        if(id>=0){productionBrowseKnownContexts[layer]=id;productionBrowseKnownMarkers[layer]=points}
    }
    private fun productionBrowsePrefetch(row:org.json.JSONObject){
        if(!productionBrowseCanRead)return
        val ids=productionBrowseRaw(row).filter{productionBrowseIsGis(it)}.map{productionBrowseGisId(it)}.filter{it>0}.toSet()
        if(ids.isEmpty())return
        Thread{
            val result=runCatching{productionContextStore.massgisPoints(ids)}
            runOnUiThread{
                if(!productionBrowseActive(row))return@runOnUiThread
                result.onSuccess{names->productionBrowseLookedUp=productionBrowseLookedUp+ids;productionBrowseNames=productionBrowseNames+names.associateBy{it.id}}
            }
        }.start()
    }
    private fun productionBrowseSearchMassgis(row:org.json.JSONObject,fromMap:Boolean){
        if(!productionBrowseCanRead||!productionBrowseAvailable(row))return
        productionForeground()
        val layout=android.widget.LinearLayout(this).apply{orientation=1;setPadding(editorDp(12),editorDp(8),editorDp(12),editorDp(8))}
        val field=android.widget.EditText(this).apply{hint="Start typing number, street, town or lot";setSingleLine(true);setText(row.getString("address"))}
        val count=android.widget.TextView(this)
        val list=android.widget.ListView(this)
        val adapter=android.widget.ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,mutableListOf<String>())
        list.adapter=adapter
        layout.addView(field);layout.addView(count);layout.addView(list,android.widget.LinearLayout.LayoutParams(-1,editorDp(330)))
        val back={productionBrowseBack(row,fromMap)}
        productionBrowseShow(row,android.app.AlertDialog.Builder(this).setTitle("Search MassGIS addresses").setView(layout)
            .setNegativeButton("Back"){_,_->back()},back)
        val d=productionContextDialog as? android.app.AlertDialog?:return
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        var gen=0
        var choices=emptyList<NativeEditorStore.Suggestion>()
        fun refresh(){
            val q=field.text.toString().trim()
            val g=++gen
            choices=emptyList();adapter.clear()
            count.text=if(q.length<2)"Type at least 2 characters" else "Searching offline…"
            if(q.length<2)return
            productionHandler.postDelayed({
                if(gen!=g||!d.isShowing||productionContextDialog!==d||!productionBrowseAvailable(row))return@postDelayed
                Thread{
                    val result=runCatching{productionContextStore.suggestions(q)}
                    runOnUiThread{
                        if(gen!=g||!d.isShowing||productionContextDialog!==d||!productionBrowseAvailable(row))return@runOnUiThread
                        result.fold({rows->
                            choices=rows
                            adapter.addAll(rows.map{it.address+"\n"+it.label})
                            count.text=if(rows.isEmpty())"No MassGIS results" else "${rows.size} candidates"
                        },{count.text=it.message?:"Offline search unavailable"})
                    }
                }.start()
            },250L)
        }
        field.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()}
            override fun afterTextChanged(s:android.text.Editable?){}
        })
        list.setOnItemClickListener{_,_,i,_->choices.getOrNull(i)?.let{p->
            if(!productionBrowseAvailable(row))return@let
            val color=productionBrowseRaw(row).firstOrNull{productionBrowseIsGis(it)}?.optString("color")?:"#F29B38"
            val pt=org.json.JSONObject().put("label","MassGIS "+p.address+" • "+p.label.removePrefix("MassGIS "))
                .put("production_original_label",p.label).put("production_address",p.address).put("production_provider_detail",p.label)
                .put("massgis_id",p.id).put("lat",p.lat).put("lon",p.lon).put("color",color).put("production_area_only",true)
            productionBrowseNames=productionBrowseNames+(p.id to p)
            productionBrowseExtra=productionBrowseExtra.filterNot{productionBrowseGisId(it)==p.id}+pt
            reviewHidden.remove(color)
            productionBrowseSelect(row,pt)
        }}
        refresh()
    }
