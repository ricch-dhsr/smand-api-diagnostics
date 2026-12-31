"""15.6.49: narrowly repair editor-owned known-good layer recovery.
Apply only AFTER 15.6.48 handoff; leave verifier, database, route and provider methods intact."""
from pathlib import Path
import sys
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path("source/osmand-api-demo-master")
base=root/"OsmAnd-api-sample/app/src/main/java/net/osmand/osmandapidemo"
p=base/"MainActivity.kt"
g=root/"OsmAnd-api-sample/app/build.gradle"
here=Path(__file__).parent
old=p.read_text()
s=old
def rep(a,b):
    global s
    assert s.count(a)==1,(a[:120],s.count(a))
    s=s.replace(a,b,1)

rep('    private val productionKnownLayers = mutableListOf<String>()','''    private val productionKnownLayers = mutableListOf<String>()
    private var editorKnownCleanupPending=0
    private var editorKnownOwnsRegistry=false''')
rep('''    private fun productionKnownLabel():String {
        val total=productionKnownPoints?.size ?: 0''','''    private fun productionKnownLabel():String {
        if(editorMode && editorKnownCleanupPending>0)
            return "Known good: cleanup pending ("+editorKnownCleanupPending+" layers) — tap to retry"
        val total=productionKnownPoints?.size ?: 0''')
rep('''        if(productionKnownPoints==null) { Toast.makeText(this,"This Tasker request has no known-good snapshot",Toast.LENGTH_LONG).show(); return }
        if(productionKnownState=="error") productionKnownEnabled=true''','''        if(productionKnownPoints==null) { Toast.makeText(this,"This Tasker request has no known-good snapshot",Toast.LENGTH_LONG).show(); return }
        if(editorMode && editorKnownCleanupPending>0){
            if(productionKnownRemove()){
                productionKnownState=if(productionKnownEnabled) "ready" else "off"
                if(productionKnownEnabled && fromMap)productionKnownSync()
            }
            productionKnownRefreshLabel()
            return
        }
        if(productionKnownState=="error") productionKnownEnabled=true''')
rep('''    private fun productionKnownRemember(layer:String,add:Boolean) {''','''    private fun productionKnownRemember(layer:String,add:Boolean):Boolean {''')
rep('''        prefs.edit().putStringSet(productionKnownRegistryKey,ids.filter { it.startsWith("production_known_") }.toSet()).commit()''','''        return prefs.edit().putStringSet(productionKnownRegistryKey,ids.filter { it.startsWith("production_known_") }.toSet()).commit()''')
rep('''    private fun productionKnownRemove() {
        if(editorMode) editorRemoveKnownContextButtons()
        if(productionMode)productionBrowseRemoveKnown()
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
    }''','''    private fun productionKnownRemove():Boolean {
        if(editorMode) editorRemoveKnownContextButtons()
        if(productionMode)productionBrowseRemoveKnown()
        productionKnownGeneration++
        val helper=mAidlHelper
        if(editorMode) {
            // Standalone and linked editors share only the production editor registry.
            // A rejected/retired Activity must never sweep another live editor's layers.
            val owner=activeOfficeEditor?.get()
            val sweep=owner===this || (owner==null && editorKnownOwnsRegistry)
            if(sweep)editorKnownOwnsRegistry=true
            val stored=if(sweep)getSharedPreferences("production_review_reference_layers",MODE_PRIVATE)
                .getStringSet(productionKnownRegistryKey,emptySet())?.toList().orEmpty() else emptyList()
            val ids=KnownGoodLayerCleanup.targets(productionKnownLayers,stored,sweep)
            val cleared=KnownGoodLayerCleanup.clear(ids,object:KnownGoodLayerCleanup.Operations{
                override fun connected():Boolean=helper?.isTaskerServiceConnected()==true
                override fun remove(id:String):Boolean=helper?.removeMapLayer(id)==true
                // False can mean absent, not permission to forget the ID.
                // An empty add is scoped to that exact registered layer; no points, no navigation.
                override fun addEmpty(id:String):Boolean=helper?.addMapLayer(id,"Known good cleanup",5.5f,emptyList<AMapPoint>(),true)==true
                override fun forget(id:String):Boolean=productionKnownRemember(id,false)
            })
            productionKnownLayers.clear()
            productionKnownLayers.addAll(cleared.pending)
            editorKnownCleanupPending=cleared.pending.size
            if(ids.isNotEmpty())routeDiag("editor known layer cleanup targets="+ids.size+" attempted="+cleared.attempted+
                " acknowledged="+cleared.acknowledged+" pending="+editorKnownCleanupPending)
        } else {
            // Existing verifier behavior and its separate ownership registry are unchanged.
            for(layer in productionKnownLayers.toList()) {
                try { if(helper?.isTaskerServiceConnected()==true && helper.removeMapLayer(layer)) productionKnownRemember(layer,false) } catch(_:Exception) {}
            }
            productionKnownLayers.clear()
        }
        productionKnownVisible=0
        productionKnownStack=null
        productionKnownRadius=-1f
        try { helper?.refreshMap() } catch(_:Exception) {}
        return !editorMode || editorKnownCleanupPending==0
    }''')
rep('''        productionKnownRemove()
        if(!editorMode) productionKnownRemoveStale()
        val generation=productionKnownGeneration''','''        if(!productionKnownRemove()){
            productionKnownState="error"
            productionKnownRefreshLabel()
            return // Don't republish over any unresolved editor layers.
        }
        if(!editorMode) productionKnownRemoveStale()
        val generation=productionKnownGeneration''')
rep('''                productionKnownLayers.add(layer)
                productionKnownRemember(layer,true)
                check(helper.addMapLayer''','''                if(editorMode){
                    // Do not publish unless the persistent registry has recorded the exact ID.
                    check(productionKnownRemember(layer,true)) { "Cannot persist known-good layer ownership" }
                    productionKnownLayers.add(layer)
                } else {
                    productionKnownLayers.add(layer)
                    productionKnownRemember(layer,true)
                }
                check(helper.addMapLayer''')
# Ensure production and editor use different registries; never remove a different feature's layers.
assert 'if(editorLive) "pending_production_editor_known_good_layers" else if(editorMode) "pending_editor_known_good_layers" else "pending_known_good_layers"' in s
assert s.count('15.6.48')==2
s=s.replace('15.6.48','15.6.49')
gradle=g.read_text()
assert gradle.count('versionName "15.6.48"')==1
g.write_text(gradle.replace('versionName "15.6.48"','versionName "15.6.49"'))
p.write_text(s)
(base/"KnownGoodLayerCleanup.java").write_text((here/"KnownGoodLayerCleanup.java").read_text())
print("15.6.49: editor registered-layer recovery, bounded retry, pending status and isolated ownership")
