from pathlib import Path
import re,shutil
root=Path("source/osmand-api-demo-master/OsmAnd-api-sample/app/src/main")
base=root/"java/net/osmand/osmandapidemo"
p=base/"MainActivity.kt"
s=p.read_text()
here=Path(__file__).parent
def change(a,b):
 global s
 assert s.count(a)==1,(a[:150],s.count(a))
 s=s.replace(a,b,1)
change("    override fun onCreate(savedInstanceState: Bundle?) {",(here/"NativeEditorMembers.kt").read_text()+"\n    override fun onCreate(savedInstanceState: Bundle?) {")
change("if (productionMode) productionStart(savedInstanceState) else setContentView(panel)","if (productionMode) productionStart(savedInstanceState) else if(editorMode) editorHome() else setContentView(panel)")
change('super.onNewIntent(intent)\n        if(productionMode) return','super.onNewIntent(intent)\n        if(productionMode || editorMode) return') if 'super.onNewIntent(intent)\n        if(productionMode) return' in s else None
change('if(productionMode) "production_review_"+productionLayerSuffix','if(productionMode || editorMode) "production_review_"+productionLayerSuffix')
change('if(productionMode) "production_selected_"+productionLayerSuffix','if(productionMode || editorMode) "production_selected_"+productionLayerSuffix')
change('if(productionMode) {\n            productionControls(row,::control,true)','if(editorMode) {\n            editorControls(row,::control)\n        } else if(productionMode) {\n            productionControls(row,::control,true)')
change('if(productionMode) return pts.filterNot','if(productionMode || editorMode) return pts.filterNot')
change('if(!productionMode) { reviewRows?.let','if(!productionMode && !editorMode) { reviewRows?.let')
change('if(productionMode) productionCamera=Triple(lat,lon,zoom)','if(productionMode || editorMode) productionCamera=Triple(lat,lon,zoom)')
change('if(!productionMode || reviewOverlay==null) returnToOsmandMap()','if((!productionMode && !editorMode) || reviewOverlay==null) returnToOsmandMap()')
change('if(productionMode) {\n                val camera=productionCamera','if(productionMode || editorMode) {\n                val camera=productionCamera')
change('if(!productionMode && reviewDbFile().exists())','if(!productionMode && !editorMode && reviewDbFile().exists())')
change('private fun reviewDb():android.database.sqlite.SQLiteDatabase { check(!productionMode)','private fun reviewDb():android.database.sqlite.SQLiteDatabase { check(!productionMode && !editorMode)')
change('productionKnownRemoveStale()\n        val generation=','if(!editorMode) productionKnownRemoveStale()\n        val generation=')
change('private val productionKnownRegistryKey = "pending_known_good_layers"','private val productionKnownRegistryKey get() = if(editorMode) "pending_editor_known_good_layers" else "pending_known_good_layers"')
change('private fun productionKnownRemove() {\n        productionKnownGeneration++','private fun productionKnownRemove() {\n        if(editorMode) editorRemoveKnownContextButtons()\n        productionKnownGeneration++')
change('val query=row.getString("address")\n        val lat=center.getDouble','val query=if(editorMode) editorDraft else row.getString("address")\n        val lat=center.getDouble')
# Filter editor-only offline suggestions without changing normal Tasker results.
change('android.app.AlertDialog.Builder(this).setTitle("OsmAnd candidates — verify against ticket").setItems(labels.toTypedArray()) { _,i ->','''if(editorMode) {
                    editorChoose("Offline OsmAnd results","osmand-search",candidates.mapIndexed { i,found ->
                        NativeEditorStore.Choice(labels[i]) {
                            val pt=editorPoint("OsmAnd "+labels[i],found.latitude,found.longitude,"#4285f4")
                            row.getJSONArray("points").put(pt)
                            editorShow(row,org.json.JSONObject(pt.toString()).put("color","#df4040"),false)
                        }
                    },{editorShow(row,reviewCustom,false)})
                    return@runOnUiThread
                }
                android.app.AlertDialog.Builder(this).setTitle("OsmAnd candidates — verify against ticket").setItems(labels.toTypedArray()) { _,i ->''')
change('productionKnownVisible+=batch.members','if(editorMode) editorRegisterMarkerLayer(layer,batch)\n                productionKnownVisible+=batch.members')
change('panel.addView(android.widget.Button(this).apply { text = "Database management"; setOnClickListener { reviewDatabaseMenu() } })','panel.addView(android.widget.Button(this).apply { text = "Database management"; setOnClickListener { reviewDatabaseMenu() } })\n            panel.addView(android.widget.Button(this).apply { text = "Known-good database editor — TEST"; setOnClickListener { startActivity(Intent(this@MainActivity,KnownGoodEditorActivity::class.java)) } })')
# In existing overlay exception handler, return to editor panel on editor error.
change('if(productionMode && !productionFinished) productionForeground() }\n    }\n    private fun reviewDetail','if(productionMode && !productionFinished) productionForeground(); if(editorMode) editorForeground() }\n    }\n    private fun reviewDetail')
# Do not let picker or import returns fall through into the old experimental manager.
pattern=r'(override\s+fun\s+onActivityResult\s*\(\s*(\w+)\s*:\s*Int\s*,\s*(\w+)\s*:\s*Int\s*,\s*(\w+)\s*:\s*(?:android\.content\.)?Intent\??\s*\)\s*\{)'
def add(m):
 return m[1]+f'\n        if(editorMode && {m[2]} in 15910..15912) {{ editorActivityResult({m[2]},{m[3]},{m[4]}); return }}'
s,n=re.subn(pattern,add,s,count=1);assert n==1
assert s.count("15.6.30 Historical Migration TEST")==2
s=s.replace("15.6.30 Historical Migration TEST","15.6.32 Known Good Editor TEST")
# Editor-only provider visibility is retained across rows. Nearby references are excluded from automatic fit.
change('if (reviewActive !== row) { reviewHidden.clear(); reviewCustom=null; reviewHighlight=null }','if (reviewActive !== row) { if(!editorMode) reviewHidden.clear(); reviewCustom=null; reviewHighlight=null }')
change('val fit=if(visible.isEmpty()) listOf(pts.getJSONObject(0)) else visible','val fitCandidates=if(editorMode) visible.filterNot { it.optBoolean("editor_nearby_massgis") } else visible\n                val fit=if(fitCandidates.isEmpty()) listOf(pts.getJSONObject(0)) else fitCandidates')
change('aidl.refreshMap()\n            if((!productionMode && !editorMode) || reviewOverlay==null) returnToOsmandMap()', 'if(editorMode) editorRegisterProviders(groups)\n            aidl.refreshMap()\n            if((!productionMode && !editorMode) || reviewOverlay==null) returnToOsmandMap()')
# Marker icon caches must be isolated between the regular production review and editor.
change('if(productionMode) "production_"+productionLayerSuffix+"_" else "review_"','if(productionMode || editorMode) "production_"+productionLayerSuffix+"_" else "review_"')
p.write_text(s)
for f in ["NativeEditorStore.kt","NativeEditorIdentity.java"]:shutil.copyfile(here/f,base/f)
(base/"KnownGoodEditorActivity.kt").write_text("""package main.java.net.osmand.osmandapidemo
class KnownGoodEditorActivity : MainActivity() {
    @Suppress("DEPRECATION")
    override fun onBackPressed(){editorBack()}
    override fun onDestroy(){editorCleanup();super.onDestroy()}
}
""")
manifest=root/"AndroidManifest.xml"
m=manifest.read_text();assert m.count("</application>")==1
manifest.write_text(m.replace("</application>",'<activity android:name="main.java.net.osmand.osmandapidemo.KnownGoodEditorActivity" android:exported="false" android:launchMode="singleTop" />\n</application>'))
helper=base/"OsmAndAidlHelper.java"
h=helper.read_text()
pos=h.rfind("}")
assert pos>0
h=h[:pos]+"""
    public long nativeEditorContext(String id,String appPackage,String layerId,java.util.List<String> pointsIds){
        return nativeEditorContext(id,appPackage,layerId,pointsIds,"Edit known good");
    }
    public long nativeEditorContext(String id,String appPackage,String layerId,java.util.List<String> pointsIds,String label){
        try {
            if(mIOsmAndAidlInterface==null)return -1L;
            AContextMenuButton button=new AContextMenuButton(15790,label,label,"","",false,true);
            ContextMenuButtonsParams params=new ContextMenuButtonsParams(button,null,id,appPackage,layerId,-1L,pointsIds);
            return mIOsmAndAidlInterface.addContextMenuButtons(params,mIOsmAndAidlCallback);
        }catch(Exception e){return -1L;}
    }
    public double[] nativeEditorMapCenter(){
        try{
            if(mIOsmAndAidlInterface==null)return null;
            Object info=null;
            for(java.lang.reflect.Method method:mIOsmAndAidlInterface.getClass().getMethods()){
                if(method.getName().equals("getAppInfo") && method.getParameterTypes().length==0){info=method.invoke(mIOsmAndAidlInterface);break;}
            }
            if(info==null)return null;
            Object loc=info.getClass().getMethod("getMapLocation").invoke(info);
            if(loc==null)return null;
            return new double[]{((Number)loc.getClass().getMethod("getLatitude").invoke(loc)).doubleValue(),((Number)loc.getClass().getMethod("getLongitude").invoke(loc)).doubleValue()};
        }catch(Exception e){return null;}
    }
"""+h[pos:]
helper.write_text(h)
print("Isolated editor activity and exact-map-marker selection integrated")
