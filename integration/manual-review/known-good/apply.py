#!/usr/bin/env python3
"""Restore the tested office map controls in Tasker production mode, without its DB access."""
from pathlib import Path
import shutil
base=Path("source/osmand-api-demo-master/OsmAnd-api-sample/app/src/main/java/net/osmand/osmandapidemo")
p=base/"MainActivity.kt"
s=p.read_text()
def change(old,new):
    global s
    assert s.count(old)==1, f"Expected one anchor: {old[:100]!r}, got {s.count(old)}"
    s=s.replace(old,new,1)
change("    override fun onCreate(savedInstanceState: Bundle?) {",Path(__file__).with_name("KnownGoodReviewMembers.kt").read_text()+"\n    override fun onCreate(savedInstanceState: Bundle?) {")
change("productionRow=row\n            reviewActive=row","productionRow=row\n            productionKnownRead()\n            reviewActive=row")
change('control("View Ticket") { productionViewTicket(row,fromMap) }','''control("View Ticket") { productionViewTicket(row,fromMap) }
        val kg=control(productionKnownLabel()) { productionKnownToggle(row,fromMap) }
        if(fromMap) productionKnownMapLabel=java.lang.ref.WeakReference(kg) else productionKnownPanelLabel=java.lang.ref.WeakReference(kg)
        productionKnownRefreshLabel()
        if(productionKnownPoints!=null) control("Nearby known-good locations") { productionKnownNearbyDialog(row,fromMap) }''')
change('if(pts.isNotEmpty()) control("Details / Location View")','control("Offline OsmAnd address search") { productionOfflineSearch(row) }\n            if(pts.isNotEmpty()) control("Details / Location View")')
change('if(fromMap) {\n            control("Fit markers")','if(fromMap) {\n            control("Provider marker visibility") { productionMarkerVisibility(row) }\n            control("Fit markers")')
change('val answer=Intent().putExtra("request_id",productionRequestId).putExtra("status",status).putExtra("reason",reason)\n            .putExtra("address",row?.optString("address") ?: "")','''val answer=Intent().putExtra("request_id",productionRequestId).putExtra("status",status).putExtra("reason",reason)
            .putExtra("address",row?.optString("address") ?: "")
            .putExtra("known_good_snapshot_count",productionKnownPoints?.size ?: -1)
            .putExtra("known_good_visible_count",productionKnownVisible)
            .putExtra("known_good_state",productionKnownState)
            .putExtra("known_good_ever_shown",productionKnownEverShown)''')
change("productionHandler.removeCallbacksAndMessages(null)\n        reviewCloseOverlay()","productionHandler.removeCallbacksAndMessages(null)\n        productionSearchGeneration++\n        productionKnownRemove()\n        reviewCloseOverlay()")
change("reviewDrawOverlay(row)\n        } catch(e: Exception) { Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show(); if(productionMode && !productionFinished) productionForeground() }","reviewDrawOverlay(row)\n            if(productionMode) productionKnownSync()\n        } catch(e: Exception) { Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show(); if(productionMode && !productionFinished) productionForeground() }")
# Only the production diagnostics receive the read-only nearby list. Never expose it to provider selection or Fit.
change('val live=reviewLivePoints(row)\n        val matching=mutableSetOf<Long>()','val live=reviewLivePoints(row)+(if(productionMode) productionKnownDiagnosticPoints(row) else emptyList())\n        val matching=mutableSetOf<Long>()\n        if(productionMode) { val key=reviewNorm(row.getString("address")); productionKnownPoints?.filter { p -> reviewNorm(p.address)==key || p.aliases.any { reviewNorm(it)==key } }?.forEach { matching.add(it.id) } }')
change('for(name in listOf("google","massgis")) {\n            val candidates=evidence?.optJSONArray(name)','''if(productionMode) {
            val google=evidence?.optJSONObject("google")
            val actual=evidence?.optJSONObject("actual")
            if(google!=null) line("Google: "+google.optString("street_address")+" "+google.optString("town")+" | "+google.optString("location_type")+" | partial="+google.opt("partial_match"),gray)
            else line("Google: "+(evidence?.optString("google_status")?.ifBlank { "unavailable" } ?: "unavailable"),gray)
            line("MassGIS: "+(actual?.optJSONArray("massgis_ids") ?: actual?.optJSONArray("candidate_ids") ?: org.json.JSONArray()).toString(),gray)
            line("Decision requirement: "+(actual?.optString("reason") ?: row.optString("reason")),gray)
            line("Known-good references are not automatic approval evidence.",gray)
        } else for(name in listOf("google","massgis")) {
            val candidates=evidence?.optJSONArray(name)''')
# In prior pre4, evidence.actual is already embedded. Keep all original location-management functions untouched.
assert s.count("15.6.27 Tasker Manual Review Experimental")==2
s=s.replace("15.6.27 Tasker Manual Review Experimental","15.6.28 Tasker Known Good Review Experimental")
# Production v15.6.29: camera after foreground (as in tested temporaryLocation),
# bounded one-shot camera, and optional Street View permission preflight.
change('productionHandler.postDelayed(productionTimeout,300000L)', 'productionHandler.postDelayed(productionTimeout,900000L)')
change('val productionTimeout = Runnable { productionFinish("timeout", "Review expired") }','val productionTimeout = Runnable { productionFinish("timeout", "Review expired after 15 minutes") }')
change('if(productionMode) {\n            if(productionFinished || row !== productionRow) return\n            reviewActive=row; reviewCustom=custom', 'var productionCamera: Triple<Double,Double,Int>? = null\n        if(productionMode) {\n            if(productionFinished || row !== productionRow) return\n            reviewActive=row; reviewCustom=custom')
change('aidl.refreshMap()\n            returnToOsmandMap()\n            if(recenter)', 'aidl.refreshMap()\n            if(!productionMode || reviewOverlay==null) returnToOsmandMap()\n            if(recenter)')
change('returnToOsmandMap()\n                aidl.setMapLocation(lat,lon,zoom,0f,true)', 'if(productionMode) productionCamera=Triple(lat,lon,zoom)\n                else { returnToOsmandMap(); aidl.setMapLocation(lat,lon,zoom,0f,true) }')
change('if(productionMode) productionKnownSync()', '''if(productionMode) {
                val camera=productionCamera
                val overlay=reviewOverlay
                if(camera!=null && overlay!=null) productionHandler.postDelayed({
                    if(!productionFinished && !isFinishing && !isDestroyed &&
                        reviewOverlay===overlay && reviewActive===row && pickerRow==null) {
                        try {
                            val centered=mAidlHelper?.setMapLocation(camera.first,camera.second,camera.third,0f,true)
                            routeDiag("production review camera centered="+centered)
                            mAidlHelper?.refreshMap()
                            if(centered!=true) Toast.makeText(this,"Map center unavailable — use Fit markers",Toast.LENGTH_SHORT).show()
                        } catch(e:Exception) { routeDiag("production review camera: "+e.message) }
                    }
                },1200L)
                productionKnownSync()
            }''')
# Keep the explicit fit control visible without scrolling through the known-good/provider menu.
change('control("View Ticket") { productionViewTicket(row,fromMap) }\n        val kg=', 'control("View Ticket") { productionViewTicket(row,fromMap) }\n        if(fromMap) control("Fit markers") { reviewMap(row,reviewCustom,true) }\n        val kg=')
change('            control("Fit markers") { reviewMap(row,reviewCustom,true) }\n','')
# This is a normal-app setup action, never a requirement to perform coordinate review.
change('panel.addView(android.widget.Button(this).apply { text = "Database management"; setOnClickListener { reviewDatabaseMenu() } })', '''panel.addView(android.widget.Button(this).apply { text = "Database management"; setOnClickListener { reviewDatabaseMenu() } })
            panel.addView(android.widget.Button(this).apply {
                text = "Location View setup"
                setOnClickListener {
                    val enabled=LocationViewService.isReady()
                    val dialog=android.app.AlertDialog.Builder(this@MainActivity).setTitle("Street View setup")
                        .setMessage(if(enabled) "Location View Accessibility is connected." else "Enable Location View under Accessibility > Installed apps before starting a route. If Android blocks the switch, open this app's App info and allow restricted settings if offered. Ordinary map review does not require this.")
                        .setNegativeButton("Close",null)
                    if(!enabled) dialog.setPositiveButton("Accessibility settings") { _,_ -> startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    dialog.show()
                }
            })''')
change('control("Details / Location View") { productionForeground(); productionDetails(row,fromMap) }','control(if(LocationViewService.isReady()) "Details / Location View" else "Details / Location View (Accessibility off)") { productionForeground(); productionDetails(row,fromMap) }')
assert s.count("15.6.28 Tasker Known Good Review Experimental")==2
s=s.replace("15.6.28 Tasker Known Good Review Experimental","15.6.29 Tasker Known Good Review Experimental")
service=base/"LocationViewService.kt"
sv=service.read_text()
anchor="        fun open(activity: Activity, lat: Double, lon: Double) {"
assert sv.count(anchor)==1
service.write_text(sv.replace(anchor,"        fun isReady(): Boolean = instance != null\n"+anchor))
p.write_text(s)
shutil.copyfile(Path(__file__).with_name("KnownGoodReferenceSnapshot.java"),base/"KnownGoodReferenceSnapshot.java")
helper=base/"OsmAndAidlHelper.java"
h=helper.read_text()
old='if (imagePoints && id != null && id.startsWith("tasker_route_")) {'
assert h.count(old)==2
# Reuse the previously validated small-marker zoom configuration only for this new layer family.
h=h.replace(old,'if (imagePoints && id != null && (id.startsWith("tasker_route_") || id.startsWith("production_known_"))) {')
helper.write_text(h)
print("Production known-good reference layer and prior review controls applied")
