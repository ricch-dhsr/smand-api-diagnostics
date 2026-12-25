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
