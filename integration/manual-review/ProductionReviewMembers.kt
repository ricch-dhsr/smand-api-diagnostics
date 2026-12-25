    // Office-only Tasker review. No production database access; result is coordinate evidence only.
    private val productionMode: Boolean get() = this is ProductionReviewActivity
    private val productionLayerSuffix = java.util.UUID.randomUUID().toString()
    private var productionRow: org.json.JSONObject? = null
    private var productionRequestId = ""
    private var productionTicket: android.net.Uri? = null
    private var productionPickerToken: String? = null
    private var productionFinished = false
    private var productionMapRequested = false
    private var productionTicketBusy = false
    private val productionHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val productionTimeout = Runnable { productionFinish("timeout", "Review expired") }
    private fun productionValid(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in 41.0..44.0 && lon in -74.0..-69.0

    private fun productionStart(state: Bundle?) {
        if (productionFinished) return
        productionRequestId = intent.getStringExtra("request_id") ?: ""
        try {
            require(callingPackage == "net.dinglisch.android.taskerm") { "Launch from Tasker using Activity for Result" }
            require(intent.action == "net.osmand.osmandapidemo.MANUAL_ADDRESS_REVIEW") { "Invalid review action" }
            require(productionRequestId.matches(Regex("[A-Za-z0-9_-]{16,100}"))) { "Missing request ID" }
            require(state == null) { "Review interrupted; start a fresh request" }
            val raw = intent.getStringExtra("review_json") ?: error("Missing review JSON")
            require(raw.length <= 180000) { "Review request too large" }
            val row = org.json.JSONObject(raw)
            val address = row.getString("address")
            require(address.isNotBlank() && address.length <= 1000) { "Invalid original ticket address" }
            val incoming = row.getJSONArray("points")
            require(incoming.length() <= 100) { "Too many provider points" }
            val pts = org.json.JSONArray()
            for (i in 0 until incoming.length()) {
                val pt = org.json.JSONObject(incoming.getJSONObject(i).toString())
                val lat = pt.getDouble("lat"); val lon = pt.getDouble("lon")
                require(lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0) { "Invalid provider coordinates" }
                require(pt.getString("label").isNotBlank() && pt.getString("label").length <= 500) { "Invalid provider label" }
                require(pt.getString("color").matches(Regex("#[0-9a-fA-F]{6}"))) { "Invalid provider color" }
                // Red belongs exclusively to the pending selection layer.
                if (pt.getString("color").equals("#df4040",true)) pt.put("color","#3276df")
                pt.remove("center_only")
                pts.put(pt)
            }
            if (pts.length() == 0) {
                val center = row.optJSONObject("search_center")
                val lat = center?.optDouble("lat",42.503) ?: 42.503
                val lon = center?.optDouble("lon",-72.331) ?: -72.331
                require(productionValid(lat,lon)) { "Invalid search center" }
                pts.put(org.json.JSONObject().put("lat",lat).put("lon",lon).put("label","Search center — not verified").put("color","#888888").put("center_only",true))
            }
            val photo = intent.data ?: error("Missing original ticket URI")
            require(photo.scheme == "content") { "Ticket must be a content URI" }
            // Check the grant and image header, not the filename or guessed ticket index.
            val opts=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            (contentResolver.openInputStream(photo) ?: error("Ticket unreadable")).use { android.graphics.BitmapFactory.decodeStream(it,null,opts) }
            require(opts.outWidth>0 && opts.outHeight>0) { "Original ticket cannot be decoded" }
            productionTicket=photo
            row.put("points",pts)
            productionRow=row
            reviewActive=row
            reviewRows=org.json.JSONArray().put(row)
            productionPanel(row)
            productionHandler.postDelayed(productionTimeout,300000L)
            // Wait briefly for the existing OsmAnd service binding; picker-only fallback remains usable.
            fun openWhenReady(attempt: Int) {
                if(productionFinished || isFinishing || isDestroyed || productionMapRequested || pickerRow!=null || productionTicketBusy) return
                if(!android.provider.Settings.canDrawOverlays(this)) return
                if(mAidlHelper?.isTaskerServiceConnected()==true) {
                    if(hasWindowFocus()) { productionMapRequested=true; reviewMap(row,reviewCustom) }
                    else if(attempt<20) productionHandler.postDelayed({ openWhenReady(attempt+1) },250L)
                } else if(attempt<20) productionHandler.postDelayed({ openWhenReady(attempt+1) },250L)
            }
            productionHandler.postDelayed({ openWhenReady(0) },250L)
        } catch(e:Exception) {
            productionFinish("error",e.message ?: "Invalid manual review request")
        }
    }

    private fun productionPanel(row:org.json.JSONObject) {
        if(productionFinished) return
        val panel=android.widget.LinearLayout(this).apply { orientation=1; setPadding(20,12,20,12) }
        panel.addView(android.widget.TextView(this).apply { textSize=20f; text=row.getString("address") })
        panel.addView(android.widget.TextView(this).apply { text="Manual verification — coordinates only\n"+row.optString("reason") })
        fun control(label:String, action:()->Unit):android.widget.TextView {
            val b=android.widget.Button(this).apply { text=label; setOnClickListener { action() } }
            panel.addView(b); return b
        }
        productionControls(row,::control,false)
        setContentView(android.widget.ScrollView(this).apply { addView(panel) })
    }

    private fun productionForeground() {
        productionMapRequested=true
        reviewCloseOverlay()
        try { startActivity(Intent(this,javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } catch(e:Exception) { Toast.makeText(this,"Return to Location Manager from Recents",Toast.LENGTH_LONG).show() }
    }

    private fun productionControls(row:org.json.JSONObject, control:(String,()->Unit)->android.widget.TextView, fromMap:Boolean) {
        val selected=reviewCustom
        control("View Ticket") { productionViewTicket(row,fromMap) }
        if(selected!=null) {
            control("Pending: "+selected.getString("label")+"\n"+String.format(java.util.Locale.US,"%.5f, %.5f",selected.getDouble("lat"),selected.getDouble("lon"))) { }
            control("Approve coordinates — return to Tasker") { productionApprove(row) }.setBackgroundColor(0xff28794b.toInt())
            control("Adjust selection") { productionMapRequested=true; reviewPicker(row) }
            control("Cancel selection") { reviewMap(row,null,false) }
            control("Location View: selected") { productionForeground(); productionLocationView(row,selected,fromMap) }
        } else {
            val pts=reviewLivePoints(row)
            for(pt in pts) {
                val label=pt.getString("label")
                control("Select: "+label+"\n"+String.format(java.util.Locale.US,"%.5f, %.5f",pt.getDouble("lat"),pt.getDouble("lon"))) {
                    productionMapRequested=true
                    val candidate=org.json.JSONObject(pt.toString()).apply { remove("marker_number"); put("source_label",label); put("label","Selected: "+label); put("color","#df4040") }
                    if(productionValid(candidate.getDouble("lat"),candidate.getDouble("lon"))) reviewMap(row,candidate,false)
                    else Toast.makeText(this,"Outside office service region; not approved",Toast.LENGTH_LONG).show()
                }.apply { if(fromMap) setOnLongClickListener { mAidlHelper?.setMapLocation(pt.getDouble("lat"),pt.getDouble("lon"),19,0f,true); true } }
            }
            if(pts.isNotEmpty()) control("Details / Location View") { productionForeground(); productionDetails(row,fromMap) }
            control("Custom location / map") { productionMapRequested=true; reviewPicker(row) }
            control("Paste coordinates") { productionMapRequested=true; reviewManual(row) }
        }
        if(fromMap) {
            control("Fit markers") { reviewMap(row,reviewCustom,true) }
            control(if(reviewStack) "Stacking: ON" else "Stacking: OFF") { reviewStack=!reviewStack; reviewMap(row,reviewCustom,false) }
            control("Review controls") { productionForeground(); productionPanel(row) }
        } else {
            control("Show in OsmAnd") {
                productionMapRequested=true
                if(!android.provider.Settings.canDrawOverlays(this)) {
                    Toast.makeText(this,"Allow floating review permission, then retry",Toast.LENGTH_LONG).show()
                    startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+packageName)))
                } else if(mAidlHelper?.isTaskerServiceConnected()!=true) Toast.makeText(this,"OsmAnd not connected; retry or use custom map",Toast.LENGTH_LONG).show()
                else reviewMap(row,reviewCustom,true)
            }
        }
        control("Cancel review — return to Tasker") { productionForeground(); productionFinish("cancelled","Cancelled by operator") }.setBackgroundColor(0xff963b3b.toInt())
    }

    private fun productionDetails(row:org.json.JSONObject,fromMap:Boolean) {
        val panel=android.widget.LinearLayout(this).apply { orientation=1; setPadding(20,12,20,12) }
        panel.addView(android.widget.TextView(this).apply { text=reviewDiagnostics(row) })
        var openingLocation=false
        val dialog=android.app.AlertDialog.Builder(this).setTitle("Provider details").setView(android.widget.ScrollView(this).apply { addView(panel) }).setPositiveButton("Back",null).create()
        for(pt in reviewLivePoints(row)) panel.addView(android.widget.Button(this).apply { text="Location View: "+pt.getString("label"); setOnClickListener { openingLocation=true; dialog.dismiss(); productionLocationView(row,pt,fromMap) } })
        dialog.setOnDismissListener { if(!productionFinished && fromMap && !openingLocation) reviewMap(row,reviewCustom,false) }
        dialog.show()
    }

    private fun productionLocationView(row:org.json.JSONObject,pt:org.json.JSONObject,fromMap:Boolean) {
        try { LocationViewService.open(this,pt.getDouble("lat"),pt.getDouble("lon")) }
        catch(e:Exception) { Toast.makeText(this,"Location View unavailable",Toast.LENGTH_LONG).show() }
        // Returning to this activity exposes the same pending selection and Show in OsmAnd.
        productionPanel(row)
    }

    private fun productionViewTicket(row:org.json.JSONObject,fromMap:Boolean) {
        if(productionTicketBusy || productionFinished) return
        val uri=productionTicket ?: return
        productionForeground()
        productionTicketBusy=true
        Thread {
            val bitmap=try {
                val opts=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it,null,opts) }
                require(opts.outWidth>0 && opts.outHeight>0)
                opts.inSampleSize=1
                while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize>2400) opts.inSampleSize*=2
                opts.inJustDecodeBounds=false
                contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it,null,opts) }
            } catch(e:Exception) { null }
            runOnUiThread {
                productionTicketBusy=false
                if(productionFinished || isFinishing || isDestroyed) { bitmap?.recycle(); return@runOnUiThread }
                if(bitmap==null) { Toast.makeText(this,"Original ticket unavailable",Toast.LENGTH_LONG).show(); if(fromMap) reviewMap(row,reviewCustom,false); return@runOnUiThread }
                val image=android.widget.ImageView(this).apply { adjustViewBounds=true; setImageBitmap(bitmap) }
                val dialog=android.app.AlertDialog.Builder(this).setTitle(row.getString("address")).setView(image).setPositiveButton("Back",null).create()
                dialog.setOnDismissListener { image.setImageDrawable(null); bitmap.recycle(); if(!productionFinished && fromMap) reviewMap(row,reviewCustom,false) }
                dialog.show()
            }
        }.start()
    }

    private fun productionPasteCoordinates(row:org.json.JSONObject) {
        productionForeground()
        val field=android.widget.EditText(this).apply { hint="Latitude, longitude"; setSingleLine(true) }
        val panel=android.widget.LinearLayout(this).apply { orientation=1; setPadding(20,12,20,12) }
        panel.addView(android.widget.TextView(this).apply { text="Copy decimal coordinates from OsmAnd and paste here. Preview is not approval." })
        panel.addView(field)
        panel.addView(android.widget.Button(this).apply { text="Paste coordinates"; setOnClickListener {
            val cb=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            field.setText(cb.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString() ?: "")
        } })
        val d=android.app.AlertDialog.Builder(this).setTitle("Custom coordinates").setView(panel).setNegativeButton("Cancel",null).setPositiveButton("Preview",null).create()
        d.show()
        d.getButton(-1).setOnClickListener {
            try {
                val xy=field.text.toString().trim().split(Regex("[,\\s]+"))
                require(xy.size==2)
                val lat=xy[0].toDouble(); val lon=xy[1].toDouble()
                require(productionValid(lat,lon))
                d.dismiss()
                reviewMap(row,org.json.JSONObject().put("label","Selected: Custom coordinates").put("source_label","Manual coordinates").put("color","#df4040").put("lat",lat).put("lon",lon),false)
            } catch(e:Exception) { field.error="Enter valid service-region decimal coordinates" }
        }
    }

    private fun productionApprove(row:org.json.JSONObject) {
        if(productionFinished || row!==productionRow) return
        val chosen=reviewCustom ?: return
        val lat=chosen.optDouble("lat"); val lon=chosen.optDouble("lon")
        if(!productionValid(lat,lon)) { Toast.makeText(this,"Invalid service-region coordinates",Toast.LENGTH_LONG).show(); return }
        productionForeground()
        productionFinish("approved","",chosen)
    }

    internal fun productionFinish(status:String, reason:String, chosen:org.json.JSONObject?=null) {
        if(!productionMode || productionFinished) return
        productionFinished=true
        val row=productionRow
        val answer=Intent().putExtra("request_id",productionRequestId).putExtra("status",status).putExtra("reason",reason)
            .putExtra("address",row?.optString("address") ?: "")
        if(status=="approved" && chosen!=null) {
            answer.putExtra("lat",chosen.getDouble("lat")).putExtra("lon",chosen.getDouble("lon"))
                .putExtra("source_label",chosen.optString("source_label","Manual"))
        }
        // RESULT_OK means a structured response was delivered, not coordinate approval.
        setResult(android.app.Activity.RESULT_OK,answer)
        productionCleanup()
        finish()
    }

    internal fun productionCleanup() {
        productionHandler.removeCallbacksAndMessages(null)
        reviewCloseOverlay()
        try { mAidlHelper?.removeMapLayer(reviewLayer); mAidlHelper?.removeMapLayer(reviewSelectedLayer); mAidlHelper?.refreshMap() } catch(e:Exception) {}
        // Clean only this session's marker images and grants, never the ticket/original DB.
        java.io.File(filesDir,"route_icons").listFiles()?.filter { it.name.startsWith("production_"+productionLayerSuffix+"_") }?.forEach { file ->
            try {
                val uri=androidx.core.content.FileProvider.getUriForFile(this,"net.osmand.osmandapidemo.fileprovider",file)
                revokeUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch(e:Exception) {}
            file.delete()
        }
        if(pickerRow!=null) { try { finishActivity(1568) } catch(e:Exception) {} }
        pickerRow=null; pickerTarget=null; productionPickerToken=null
    }
