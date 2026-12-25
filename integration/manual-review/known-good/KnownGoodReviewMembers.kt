    // Production review uses the same purple color and review settings as office-picker-v058.
    // Snapshot is granted by Tasker, never read from a database here.
    private val productionKnownColor = "#a855f7"
    private var productionKnownPoints: List<KnownGoodReferenceSnapshot.Point>? = null
    private var productionKnownEnabled = true
    private var productionKnownState = "not_supplied"
    private var productionKnownGeneration = 0
    private var productionKnownVisible = 0
    private var productionKnownEverShown = false
    private var productionKnownStack: Boolean? = null
    private var productionKnownRadius = -1f
    private val productionKnownLayers = mutableListOf<String>()
    private val productionKnownIcons = mutableMapOf<Int, android.net.Uri>()
    private var productionKnownMapLabel: java.lang.ref.WeakReference<android.widget.TextView>? = null
    private var productionKnownPanelLabel: java.lang.ref.WeakReference<android.widget.TextView>? = null
    private var productionSearchBusy = false
    private var productionSearchGeneration = 0
    private val productionKnownRegistryKey = "pending_known_good_layers"

    private fun productionKnownRead() {
        val raw=intent.getStringExtra("known_good_uri") ?: return // v0.2 bridge compatibility
        val uri=android.net.Uri.parse(raw)
        require(uri.scheme=="content") { "Known-good snapshot must use a read-only content URI" }
        val count=intent.getIntExtra("known_good_snapshot_count",-1)
        val stream=contentResolver.openInputStream(uri) ?: error("Known-good snapshot unreadable")
        stream.use { input ->
            // Bound bytes before parsing; avoid binder size limits and uncontrolled allocation.
            val out=java.io.ByteArrayOutputStream()
            val buffer=ByteArray(16384)
            var total=0
            while(true) { val n=input.read(buffer); if(n<0) break; total+=n; require(total<=16*1024*1024) { "Known-good snapshot too large" }; out.write(buffer,0,n) }
            val reader=java.io.InputStreamReader(java.io.ByteArrayInputStream(out.toByteArray()), Charsets.UTF_8)
            reader.use { productionKnownPoints=KnownGoodReferenceSnapshot.read(it,productionRequestId,count) }
        }
        productionKnownState="ready"
    }

    private fun productionKnownLabel():String {
        val total=productionKnownPoints?.size ?: 0
        return when(productionKnownState) {
            "not_supplied" -> "Known good: not supplied (update Tasker)"
            "ready" -> "● Known good: $total loaded"
            "loading" -> "● Known good: $productionKnownVisible/$total loading"
            "shown" -> "● Known good: $total / $total shown"
            "off" -> "○ Known good: OFF ($total)"
            else -> "Known-good layer failed — tap to retry"
        }
    }
    private fun productionKnownRefreshLabel() {
        val label=productionKnownLabel()
        for(v in listOfNotNull(productionKnownMapLabel?.get(),productionKnownPanelLabel?.get())) {
            val text=android.text.SpannableString(label)
            if(label.startsWith("●")||label.startsWith("○")) text.setSpan(android.text.style.ForegroundColorSpan(android.graphics.Color.parseColor(productionKnownColor)),0,1,0)
            v.text=text
        }
    }
    private fun productionKnownToggle(row:org.json.JSONObject,fromMap:Boolean) {
        if(productionKnownPoints==null) { Toast.makeText(this,"This Tasker request has no known-good snapshot",Toast.LENGTH_LONG).show(); return }
        if(productionKnownState=="error") productionKnownEnabled=true
        else productionKnownEnabled=!productionKnownEnabled
        if(!productionKnownEnabled) {
            productionKnownRemove()
            productionKnownState="off"
        } else {
            productionKnownState="ready"
            if(fromMap) productionKnownSync()
        }
        productionKnownRefreshLabel()
    }

    private fun productionKnownRemember(layer:String,add:Boolean) {
        val prefs=getSharedPreferences("production_review_reference_layers",MODE_PRIVATE)
        val ids=prefs.getStringSet(productionKnownRegistryKey,emptySet())?.toMutableSet() ?: mutableSetOf()
        if(add) ids.add(layer) else ids.remove(layer)
        // Only names from this feature, never legacy, truck or provider layers.
        prefs.edit().putStringSet(productionKnownRegistryKey,ids.filter { it.startsWith("production_known_") }.toSet()).commit()
    }
    private fun productionKnownRemove() {
        productionKnownGeneration++
        val helper=mAidlHelper
        for(layer in productionKnownLayers.toList()) {
            try { if(helper?.isTaskerServiceConnected()==true && helper.removeMapLayer(layer)) productionKnownRemember(layer,false) } catch(_:Exception) {}
        }
        productionKnownLayers.clear()
        productionKnownVisible=0
        productionKnownStack=null
        productionKnownRadius=-1f
        try { helper?.refreshMap() } catch(_:Exception) {}
    }
    private fun productionKnownRemoveStale() {
        val helper=mAidlHelper ?: return
        if(!helper.isTaskerServiceConnected()) return
        val pending=getSharedPreferences("production_review_reference_layers",MODE_PRIVATE)
            .getStringSet(productionKnownRegistryKey,emptySet())?.toList() ?: emptyList()
        for(layer in pending) if(layer.startsWith("production_known_") && layer !in productionKnownLayers) {
            try { if(helper.removeMapLayer(layer)) productionKnownRemember(layer,false) } catch(_:Exception) {}
        }
    }

    private fun productionKnownIcon(count:Int):android.net.Uri {
        productionKnownIcons[count]?.let { return it }
        val bitmap=android.graphics.Bitmap.createBitmap(80,80,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(bitmap)
        val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color=android.graphics.Color.parseColor(productionKnownColor)
        canvas.drawCircle(40f,40f,if(count>1) 34f else 26f,paint)
        paint.color=android.graphics.Color.WHITE; paint.style=android.graphics.Paint.Style.STROKE; paint.strokeWidth=3f
        canvas.drawCircle(40f,40f,if(count>1) 34f else 26f,paint)
        if(count>1) {
            paint.style=android.graphics.Paint.Style.FILL; paint.textSize=30f; paint.textAlign=android.graphics.Paint.Align.CENTER
            canvas.drawText(count.toString(),40f,40f-(paint.ascent()+paint.descent())/2f,paint)
        }
        val file=java.io.File(java.io.File(filesDir,"route_icons").apply { mkdirs() },"production_"+productionLayerSuffix+"_known_"+count+".png")
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        bitmap.recycle()
        val uri=androidx.core.content.FileProvider.getUriForFile(this,"net.osmand.osmandapidemo.fileprovider",file)
        for(pkg in listOf("net.osmand.plus","net.osmand")) try { grantUriPermission(pkg,uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch(_:Exception) {}
        productionKnownIcons[count]=uri
        return uri
    }

    // Publish each bounded chunk via the existing addMapLayer(list of AMapPoint) API.
    // Reference layers have lower z-order than provider/selected layers, and aren't part of Fit.
    private fun productionKnownSync() {
        val points=productionKnownPoints ?: return
        if(!productionKnownEnabled || productionFinished || productionKnownState=="error") return
        val helper=mAidlHelper ?: return
        if(!helper.isTaskerServiceConnected()) return
        val radius=reviewDistance("stack_m",5f)
        if((productionKnownState=="shown" || productionKnownState=="loading") && productionKnownStack==reviewStack && productionKnownRadius==radius) return
        productionKnownRemove()
        productionKnownRemoveStale()
        val generation=productionKnownGeneration
        productionKnownStack=reviewStack; productionKnownRadius=radius
        productionKnownState="loading"
        productionKnownRefreshLabel()
        val batches=KnownGoodReferenceSnapshot.batches(points,reviewStack,radius.toDouble())
        fun send(index:Int) {
            if(productionFinished || !productionKnownEnabled || generation!=productionKnownGeneration) return
            if(index>=batches.size) {
                productionKnownState="shown"; productionKnownEverShown=true
                productionKnownVisible=points.size
                try { helper.refreshMap() } catch(_:Exception) {}
                productionKnownRefreshLabel()
                return
            }
            try {
                check(helper.isTaskerServiceConnected()) { "OsmAnd disconnected" }
                val batch=batches[index]
                val layer="production_known_"+productionLayerSuffix+"_"+generation+"_"+index
                val mapped=batch.groups.map { group ->
                    val p=group.first()
                    val count=group.points.size
                    val label=if(count==1) p.address else "$count known-good locations"
                    val details=group.points.map { point -> point.address+" (#"+point.id+")" }
                    AMapPoint("kg_"+p.id,"",label,"Known good — reference only",layer,
                        android.graphics.Color.parseColor(productionKnownColor),ALatLon(p.lat,p.lon),details,
                        mapOf(AMapPoint.POINT_IMAGE_URI_PARAM to productionKnownIcon(count).toString()))
                }
                productionKnownLayers.add(layer)
                productionKnownRemember(layer,true)
                check(helper.addMapLayer(layer,"Known good ("+(index+1)+"/"+batches.size+")",5.5f,mapped,true)) { "OsmAnd rejected known-good layer" }
                productionKnownVisible+=batch.members
                productionKnownRefreshLabel()
                // Run in small UI-safe batches; a Cancel/toggle invalidates all queued callbacks.
                productionHandler.postDelayed({ send(index+1) },25L)
            } catch(e:Exception) {
                productionKnownRemove()
                productionKnownState="error"
                productionKnownRefreshLabel()
                Toast.makeText(this,"Known-good layer not loaded; tap to retry",Toast.LENGTH_LONG).show()
            }
        }
        productionHandler.post { send(0) }
    }

    // Preserve the prior configured nearby radius, read-only details and View on map workflow.
    private fun productionKnownJson(p:KnownGoodReferenceSnapshot.Point):org.json.JSONObject =
        org.json.JSONObject().put("location_id",p.id).put("label","Known good "+p.address).put("color",productionKnownColor).put("lat",p.lat).put("lon",p.lon)

    private fun productionKnownNearby(row:org.json.JSONObject):List<KnownGoodReferenceSnapshot.Point> {
        val refs=productionKnownPoints ?: return emptyList()
        val origins=reviewLivePoints(row).toMutableList()
        reviewCustom?.let { origins.add(it) }
        if(origins.isEmpty()) origins.add(row.getJSONArray("points").getJSONObject(0))
        val radius=reviewDistance("nearby_m",30f)
        val ranked=mutableListOf<Pair<KnownGoodReferenceSnapshot.Point,Float>>()
        for(p in refs) {
            var smallest=Float.MAX_VALUE
            for(o in origins) {
                val d=FloatArray(1)
                android.location.Location.distanceBetween(p.lat,p.lon,o.getDouble("lat"),o.getDouble("lon"),d)
                if(d[0]<smallest) smallest=d[0]
            }
            if(smallest<=radius)ranked.add(Pair(p,smallest))
        }
        return ranked.sortedBy { it.second }.map { it.first }
    }
    private fun productionKnownNearbyDialog(row:org.json.JSONObject,fromMap:Boolean) {
        productionForeground()
        val nearby=productionKnownNearby(row)
        val radius=reviewDistance("nearby_m",30f)
        val builder=android.app.AlertDialog.Builder(this).setTitle("Nearby known-good locations ($radius m)")
        if(nearby.isEmpty()) builder.setMessage("No verified reference within the configured radius. All available known-good markers remain on the map.")
        else builder.setItems(nearby.mapIndexed { i,p -> "KG "+(i+1)+" — "+p.address+" (#"+p.id+")" }.toTypedArray()) { _,i ->
            productionKnownDetails(row,nearby[i],fromMap)
        }
        builder.setNegativeButton("Return to map") { _,_ -> reviewMap(row,reviewCustom,false) }
        builder.setOnCancelListener { if(!productionFinished && fromMap) reviewMap(row,reviewCustom,false) }.show()
    }
    private fun productionKnownDetails(row:org.json.JSONObject,p:KnownGoodReferenceSnapshot.Point,fromMap:Boolean) {
        val metadata=if(p.verifiedBy=="OriginalKnownGood") "Original known-good database" else p.verifiedBy.ifBlank { "Not recorded" }
        val text=p.address+"\nID #"+p.id+"\n"+p.lat+", "+p.lon+"\n\nVerification: "+metadata+"\nVerified date: "+p.verifiedDate.ifBlank { "Not recorded" }+"\n\nAliases ("+p.aliases.size+"):\n"+p.aliases.joinToString("\n")
        android.app.AlertDialog.Builder(this).setTitle("Known-good location details — read only").setMessage(text)
            .setPositiveButton("View on map") { _,_ ->
                if(!productionKnownEnabled) { productionKnownEnabled=true; productionKnownState="ready" }
                reviewMap(row,reviewCustom,false)
                mAidlHelper?.setMapLocation(p.lat,p.lon,19,0f,true)
            }.setNeutralButton("Location View") { _,_ -> productionLocationView(row,productionKnownJson(p),fromMap) }
            .setNegativeButton("Back") { _,_ -> productionKnownNearbyDialog(row,fromMap) }
            .show()
    }
    private fun productionKnownDiagnosticPoints(row:org.json.JSONObject):List<org.json.JSONObject> =
        productionKnownNearby(row).mapIndexed { i,p -> productionKnownJson(p).put("marker_number",i+1) }

    // Existing OsmAnd offline AIDL search, as in the prior batch/interactive test workflow.
    // A returned result is only a candidate and still requires explicit coordinate approval.
    private fun productionOfflineSearch(row:org.json.JSONObject) {
        if(productionSearchBusy || productionFinished) return
        val helper=mAidlHelper ?: return
        if(!helper.isTaskerServiceConnected()){Toast.makeText(this,"OsmAnd not connected",Toast.LENGTH_SHORT).show();return}
        productionForeground()
        productionSearchBusy=true
        val generation=++productionSearchGeneration
        val center=reviewCustom ?: row.getJSONArray("points").getJSONObject(0)
        val query=row.getString("address")
        val lat=center.getDouble("lat");val lon=center.getDouble("lon")
        Toast.makeText(this,"Searching OsmAnd offline…",Toast.LENGTH_SHORT).show()
        Thread {
            var failure=""
            val received=java.util.concurrent.atomic.AtomicReference<List<net.osmand.aidlapi.search.SearchResult>?>(null)
            val latch=java.util.concurrent.CountDownLatch(1)
            try {
                val accepted=helper.experimentalAddressSearch(query,lat,lon,7,100) { rows -> received.set(rows?.toList());latch.countDown() }
                if(!accepted)failure="OsmAnd rejected search"
                else if(!latch.await(15,java.util.concurrent.TimeUnit.SECONDS))failure="OsmAnd search timed out"
            } catch(e:Exception) { failure=e.message ?: "Search failed" }
            val candidates=received.get().orEmpty().filter { productionValid(it.latitude,it.longitude) }.distinctBy { Triple(it.localName,it.latitude,it.longitude) }.take(25)
            runOnUiThread {
                if(productionFinished || isDestroyed || generation!=productionSearchGeneration) return@runOnUiThread
                productionSearchBusy=false
                if(failure.isNotBlank()||candidates.isEmpty()) {
                    android.app.AlertDialog.Builder(this).setTitle("OsmAnd offline search").setMessage(failure.ifBlank { "No usable candidates" }).setPositiveButton("Return to map") { _,_ -> reviewMap(row,reviewCustom,false) }.show()
                    return@runOnUiThread
                }
                val labels=candidates.map { item -> listOfNotNull(item.localName,item.localTypeName,item.alternateName).filter { it.isNotBlank() }.joinToString(" — ").ifBlank { "OsmAnd candidate" } }
                android.app.AlertDialog.Builder(this).setTitle("OsmAnd candidates — verify against ticket").setItems(labels.toTypedArray()) { _,i ->
                    val found=candidates[i]
                    val label=("OsmAnd "+labels[i]).take(480)
                    val pt=org.json.JSONObject().put("label",label).put("color","#4285f4").put("lat",found.latitude).put("lon",found.longitude)
                    val old=row.getJSONArray("points")
                    if(old.length()<100) old.put(pt)
                    val chosen=org.json.JSONObject(pt.toString()).put("source_label",label).put("label","Selected: "+label).put("color","#df4040")
                    reviewMap(row,chosen,false)
                }.setNegativeButton("Return to map") { _,_ -> reviewMap(row,reviewCustom,false) }.setOnCancelListener { if(!productionFinished)reviewMap(row,reviewCustom,false) }.show()
            }
        }.start()
    }

    private fun productionMarkerVisibility(row:org.json.JSONObject) {
        productionForeground()
        val groups=reviewLivePoints(row).groupBy { it.getString("color") }.entries.toList()
        val states=groups.map { it.key !in reviewHidden }.toBooleanArray()
        android.app.AlertDialog.Builder(this).setTitle("Provider marker visibility")
            .setMultiChoiceItems(groups.map { it.value.first().getString("label")+" ("+it.value.size+")" }.toTypedArray(),states) { _,i,checked -> states[i]=checked }
            .setPositiveButton("Return to map") { _,_ ->
                for(i in groups.indices) if(states[i]) reviewHidden.remove(groups[i].key) else reviewHidden.add(groups[i].key)
                reviewMap(row,reviewCustom,false)
            }.setNeutralButton("Show all") { _,_ -> reviewHidden.clear();reviewMap(row,reviewCustom,false) }
            .setNegativeButton("Cancel") { _,_ -> reviewMap(row,reviewCustom,false) }
            .show()
    }
