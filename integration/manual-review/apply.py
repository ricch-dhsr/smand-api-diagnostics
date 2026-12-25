#!/usr/bin/env python3
"""Apply the office-only production review bridge after all existing workflow patches."""
from pathlib import Path
import re

root = Path('source/osmand-api-demo-master/OsmAnd-api-sample/app/src/main')
p = root/'java/net/osmand/osmandapidemo/MainActivity.kt'
s = p.read_text()

def change(old, new):
    global s
    assert s.count(old) == 1, f'Expected one patch anchor: {old[:100]!r}, got {s.count(old)}'
    s = s.replace(old, new, 1)

# The dedicated standard-launch activity is isolated from the legacy import/review session.
s, n = re.subn(r'(?m)^(\s*)(?:public\s+)?class MainActivity\b', r'\1open class MainActivity', s, count=1)
assert n == 1, 'MainActivity declaration not found'
change('    override fun onCreate(savedInstanceState: Bundle?) {', (Path(__file__).with_name('ProductionReviewMembers.kt').read_text()+'\n    override fun onCreate(savedInstanceState: Bundle?) {'))
change('setContentView(panel)', 'if (productionMode) productionStart(savedInstanceState) else setContentView(panel)')
change('super.onNewIntent(intent)', 'super.onNewIntent(intent)\n        if(productionMode) return')
# Keep unique AIDL layer identifiers and marker files; the normal review uses its original identifiers.
change('private val reviewLayer = "provider_review_v053"', 'private val reviewLayer: String get() = if(productionMode) "production_review_"+productionLayerSuffix else "provider_review_v053"')
change('private val reviewSelectedLayer = "provider_review_selected_v057"', 'private val reviewSelectedLayer: String get() = if(productionMode) "production_selected_"+productionLayerSuffix else "provider_review_selected_v057"')
change('val file=java.io.File(dir,"review_"+group.joinToString', 'val file=java.io.File(dir,(if(productionMode) "production_"+productionLayerSuffix+"_" else "review_")+group.joinToString')
# Map rendering and draggable overlay are reused. The dedicated controls have no DB actions.
change('if(reviewMergePair!=null) {\n            val merge=reviewMergePair!!', 'if(productionMode) {\n            productionControls(row,::control,true)\n        } else if(reviewMergePair!=null) {\n            val merge=reviewMergePair!!')
change('private fun reviewMap(row: org.json.JSONObject, custom: org.json.JSONObject? = null, recenter: Boolean = true) {\n        try {', '''private fun reviewMap(row: org.json.JSONObject, custom: org.json.JSONObject? = null, recenter: Boolean = true) {
        if(productionMode) {
            if(productionFinished || row !== productionRow) return
            reviewActive=row; reviewCustom=custom
            productionPanel(row)
            if(mAidlHelper?.isTaskerServiceConnected()!=true || !android.provider.Settings.canDrawOverlays(this)) return
        }
        try {''')
change('reviewRows?.let { rows -> val i=(0 until rows.length()).firstOrNull { rows.getJSONObject(it) === row }; if(i!=null) reviewPrefs().edit().putInt("index_"+reviewDataset(),i).commit() }', 'if(!productionMode) { reviewRows?.let { rows -> val i=(0 until rows.length()).firstOrNull { rows.getJSONObject(it) === row }; if(i!=null) reviewPrefs().edit().putInt("index_"+reviewDataset(),i).commit() } }')
change('reviewDrawOverlay(row)\n        } catch(e: Exception) { Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show() }\n    }\n    private fun reviewDetail', 'reviewDrawOverlay(row)\n        } catch(e: Exception) { Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show(); if(productionMode && !productionFinished) productionForeground() }\n    }\n    private fun reviewDetail')
# An unverified search-center point is only a camera anchor, never an approval candidate.
change('val pts=(0 until arr.length()).map { arr.getJSONObject(it) }.toMutableList()\n        if(!reviewDbFile().exists()) return pts', 'val pts=(0 until arr.length()).map { arr.getJSONObject(it) }.toMutableList()\n        if(productionMode) return pts.filterNot { it.optBoolean("center_only",false) }\n        if(!reviewDbFile().exists()) return pts')
change('if(reviewDbFile().exists()) reviewDb().use { db -> val address=row.getString("address");', 'if(!productionMode && reviewDbFile().exists()) reviewDb().use { db -> val address=row.getString("address");')
# Defense-in-depth: no inherited experimental DB access or save operation in a Tasker review.
change('private fun reviewDb()=android.database.sqlite.SQLiteDatabase.openDatabase(reviewDbFile().path,null,android.database.sqlite.SQLiteDatabase.OPEN_READWRITE or android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS)', 'private fun reviewDb():android.database.sqlite.SQLiteDatabase { check(!productionMode) { "Tasker owns production DB writes" }; return android.database.sqlite.SQLiteDatabase.openDatabase(reviewDbFile().path,null,android.database.sqlite.SQLiteDatabase.OPEN_READWRITE or android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS) }')
change('private fun reviewCommit(row:org.json.JSONObject,chosen:org.json.JSONObject,record:org.json.JSONObject) {','private fun reviewCommit(row:org.json.JSONObject,chosen:org.json.JSONObject,record:org.json.JSONObject) {\n        check(!productionMode) { "Tasker owns production DB writes" }')
change('private fun reviewSave(row: org.json.JSONObject, advance: Boolean, unverified:Boolean=false) {','private fun reviewSave(row: org.json.JSONObject, advance: Boolean, unverified:Boolean=false) {\n        if(productionMode) return')
# Preserve legacy picker semantics; production mode adds a per-launch correlated token and original image grant.
change('intent.putExtra("address",target?.getString("label") ?: row.getString("address"))\n            startActivityForResult(intent,1568)', '''intent.putExtra("address",target?.getString("label") ?: row.getString("address"))
            if(productionMode) {
                check(row===productionRow && !productionFinished && target==null)
                val token=productionRequestId+"_"+java.util.UUID.randomUUID().toString()
                productionPickerToken=token
                val uri=productionTicket ?: error("Original ticket unavailable")
                intent.putExtra("request_id",token).putExtra("ticket_uri",uri.toString())
                intent.data=uri
                intent.clipData=android.content.ClipData.newRawUri("Original ticket",uri)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(intent,1568)''')
change('if(target!=null) reviewManage(row) else reviewManual(row)', 'if(productionMode) { productionPickerToken=null; productionForeground(); productionPanel(row) } else if(target!=null) reviewManage(row) else reviewManual(row)')
change('val lon=data?.getDoubleExtra("lon",Double.NaN) ?: Double.NaN\n        if(target!=null)', '''val lon=data?.getDoubleExtra("lon",Double.NaN) ?: Double.NaN
        if(productionMode) {
            val token=productionPickerToken; productionPickerToken=null
            if(productionFinished || row!==productionRow) return
            if(code==android.app.Activity.RESULT_OK && token!=null && data?.getStringExtra("request_id")==token && productionValid(lat,lon)) {
                reviewMap(row,org.json.JSONObject().put("label","Selected: Custom location").put("source_label","Manual map").put("color","#df4040").put("lat",lat).put("lon",lon),false)
            } else {
                if(code==android.app.Activity.RESULT_OK) Toast.makeText(this,"Picker response rejected; selection unchanged",Toast.LENGTH_LONG).show()
                reviewMap(row,reviewCustom,false)
            }
            return
        }
        if(target!=null)''')
change('private fun reviewManual(row: org.json.JSONObject) {\n        reviewDismissDetails()', 'private fun reviewManual(row: org.json.JSONObject) {\n        if(productionMode) { productionPasteCoordinates(row); return }\n        reviewDismissDetails()')
# If an overlay fails to attach, take the user back to the dedicated controls rather than strand them.
change('try { wm.addView(root,lp); reviewOverlay=root } catch(e: Exception) { Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show() }', 'try { wm.addView(root,lp); reviewOverlay=root } catch(e: Exception) { Toast.makeText(this,e.toString(),Toast.LENGTH_LONG).show(); if(productionMode) productionForeground() }')
s=s.replace('15.6.26 Office Experimental','15.6.27 Tasker Manual Review Experimental')
p.write_text(s)
(p.parent/'ProductionReviewActivity.kt').write_text('''package main.java.net.osmand.osmandapidemo

/** Separate Activity for one Tasker Activity-for-Result call. No legacy review DB UI. */
class ProductionReviewActivity : MainActivity() {
    @Suppress("DEPRECATION")
    override fun onBackPressed() { productionFinish("cancelled", "Back pressed") }
    override fun onDestroy() { productionCleanup(); super.onDestroy() }
}
''')
manifest=root/'AndroidManifest.xml'
m=manifest.read_text()
assert m.count('</application>')==1 and 'ProductionReviewActivity' not in m
m=m.replace('</application>', '<activity android:name="main.java.net.osmand.osmandapidemo.ProductionReviewActivity" android:exported="true" />\n</application>')
manifest.write_text(m)
print('Office manual review request/result bridge applied')
