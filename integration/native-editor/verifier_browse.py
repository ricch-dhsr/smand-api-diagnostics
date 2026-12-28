"""15.6.45: restore verified review/editor browsing to production verifier; no decision or write changes."""
from pathlib import Path
import re
root=Path("source/osmand-api-demo-master/OsmAnd-api-sample/app")
p=root/"src/main/java/net/osmand/osmandapidemo/MainActivity.kt"
store=p.with_name("NativeEditorStore.kt")
s=p.read_text()
def replace(old,new):
    global s
    assert s.count(old)==1,(old[:140],s.count(old))
    s=s.replace(old,new,1)
def section(start,end,new):
    global s
    a=s.index(start); b=s.index(end,a)
    s=s[:a]+new+s[b:]
members=Path("integration/native-editor/VerifierBrowseMembers.kt").read_text()
anchor="    private fun productionKnownDiagnosticPoints(row:org.json.JSONObject):List<org.json.JSONObject> ="
replace(anchor,members+"\n"+anchor)
# The original producer array remains unmodified. The browse-only reference set is held separately.
replace('        if(productionMode || editorMode) return pts.filterNot { it.optBoolean("center_only",false) }',
        '        if(productionMode) return productionBrowseDecorate(pts.filterNot { it.optBoolean("center_only",false) })\n        if(editorMode) return pts.filterNot { it.optBoolean("center_only",false) }')
replace('        val live=reviewLivePoints(row)+(if(productionMode) productionKnownDiagnosticPoints(row) else emptyList())',
        '        val live=reviewLivePoints(row).filterNot{productionMode&&it.optBoolean("production_area_only")}+(if(productionMode) productionKnownDiagnosticPoints(row) else emptyList())')
replace('            productionKnownRead()\n            reviewActive=row','            productionKnownRead()\n            productionBrowsePrefetch(row)\n            reviewActive=row')
# Keep both original provider evidence and a pending selection as the origins for ticket-based nearby KG.
replace('        val origins=reviewLivePoints(row).toMutableList()\n        reviewCustom?.let { origins.add(it) }',
        '        val origins=reviewLivePoints(row).filterNot{it.optBoolean("production_area_only")}.toMutableList()\n        reviewCustom?.let { origins.add(it) }')
section('    private fun productionKnownNearbyDialog(row:org.json.JSONObject,fromMap:Boolean) {',
        '    // Live contextual maintenance for the exact ticket being verified.',
'''    private fun productionKnownNearbyDialog(row:org.json.JSONObject,fromMap:Boolean) {
        if(!productionBrowseAvailable(row))return
        val nearby=productionKnownNearby(row)
        val radius=reviewDistance("nearby_m",30f)
        productionBrowseList(row,"Nearby known-good locations ($radius m)",
            nearby.mapIndexed{i,p->BrowseChoice("KG "+(i+1)+" — "+p.address+" (#"+p.id+") • "+p.aliases.size+" aliases",p.aliases.joinToString(" ")){
                productionBrowseKnownReturn={productionKnownNearbyDialog(row,fromMap)}
                productionKnownDetails(row,p,fromMap)
            }},{productionBrowseBack(row,fromMap)},description="Nearby to original ticket evidence or the pending selection. Filter by address or alias.")
    }
''')
# Preserve the origin list when returning from a contextual selection.
replace('        val back={productionKnownNearbyDialog(row,fromMap)}\n        val reopen={productionContextManage(row,e,fromMap)}',
        '        val back={productionBrowseReturnKnown(row,fromMap)}\n        val reopen={productionContextManage(row,e,fromMap)}')
replace('            .setNegativeButton("Back") { _,_ -> productionKnownNearbyDialog(row,fromMap) }\n            .show()\n    }',
        '            .setNegativeButton("Back") { _,_ -> productionBrowseReturnKnown(row,fromMap) }\n            .show()\n    }')
replace('        items.add("View on map" to {productionContextView(row,e)})',
        '''        items.add("View on map" to {productionContextView(row,e)})
        items.add("Preview this location for current ticket" to {
            productionContextShow(row,android.app.AlertDialog.Builder(this).setTitle("Preview known-good coordinates")
                .setMessage("If this is the same delivery identity, prefer Add current address as alias. Otherwise verify the ticket and location independently. Preview is not approval.")
                .setPositiveButton("Preview"){_,_->productionBrowseSelect(row,productionContextPoint(e).put("label","Known good "+e.address))}
                .setNegativeButton("Back"){_,_->reopen()},reopen)
        })''')
replace('        reviewMap(row,reviewCustom,false)\n        mAidlHelper?.setMapLocation(e.lat,e.lon,19,0f,true)\n    }\n    private fun productionContextDetails',
        '        productionBrowseFocus(row,productionContextPoint(e))\n    }\n    private fun productionContextDetails')
# Full compact production menu: original visual review + editor browsing commands, no per-point rows.
section('    private fun productionControls(row:org.json.JSONObject, control:(String,()->Unit)->android.widget.TextView, fromMap:Boolean) {',
        '    private fun productionDetails(row:org.json.JSONObject,fromMap:Boolean) {',
'''    private fun productionControls(row:org.json.JSONObject, control:(String,()->Unit)->android.widget.TextView, fromMap:Boolean) {
        if(productionContextControls(row,control,fromMap))return
        val selected=reviewCustom
        if(productionHistorical)control("Historical evidence — no ticket photo"){productionBrowseDiagnostics(row,fromMap)}
        else {
            val reason=productionNotice(row)
            control("⚠ "+reason.title+"\\nView verification reason"){productionShowReason(row,fromMap)}.apply {
                setBackgroundColor(0xff755020.toInt());setTextColor(0xffffdd99.toInt())
                if(this is android.widget.Button)setAllCaps(false)
                contentDescription=reason.title+". View full verification reason."
            }
            control("View Ticket"){productionViewTicket(row,fromMap)}
            if(productionCanCorrect)control("Correct address and reverify"){productionViewTicket(row,fromMap,true)}
        }
        if(selected!=null){
            control("Pending: "+selected.getString("label")+"\\n"+productionBrowseCoords(selected)){}
            control("Approve coordinates — return to Tasker"){productionApprove(row)}.setBackgroundColor(0xff28794b.toInt())
            control("Adjust selection"){productionMapRequested=true;reviewPicker(row)}
            control("Cancel selection"){reviewMap(row,null,false)}
            control("Location View: selected"){productionForeground();productionLocationView(row,selected,fromMap)}
        }
        if(fromMap)control("Fit markers"){reviewMap(row,reviewCustom,true)}
        val gisPoints=reviewLivePoints(row).filter{productionBrowseIsGis(it)}
        val gisColors=gisPoints.map{it.getString("color")}.toSet()
        val shownCount=gisPoints.count{it.getString("color") !in reviewHidden}
        val gisCount=gisPoints.size
        val gisLabel=when{
            gisCount==0->"○ MassGIS: no candidates"
            shownCount==0->"○ MassGIS: OFF ($gisCount points)"
            shownCount==gisCount->"● MassGIS: ON ($gisCount points)"
            else->"● MassGIS: ON ($shownCount/$gisCount points)"
        }
        val gis=control(gisLabel){
            if(gisColors.isNotEmpty()){
                if(gisColors.any{it !in reviewHidden})reviewHidden.addAll(gisColors)else reviewHidden.removeAll(gisColors)
                reviewMap(row,reviewCustom,false)
            }
        }
        reviewIndicator(gis,gisLabel,gisPoints.firstOrNull()?.getString("color")?:"#F29B38")
        if(productionBrowseCanRead){
            control("Nearby MassGIS addresses"){productionBrowseNearbyGis(row,fromMap)}
            control("MassGIS near map center / range"){productionBrowseRangeMenu(row,fromMap)}
        }
        if(gisCount>0)control("Select MassGIS candidate ($gisCount)"){productionBrowseProviderList(row,fromMap,true)}
        val kg=control(productionKnownLabel()){productionKnownToggle(row,fromMap)}
        if(fromMap)productionKnownMapLabel=java.lang.ref.WeakReference(kg)else productionKnownPanelLabel=java.lang.ref.WeakReference(kg)
        productionKnownRefreshLabel()
        if(productionKnownPoints!=null){
            control("Nearby known-good locations"){productionKnownNearbyDialog(row,fromMap)}
            control("Select known good near map center"){productionBrowseKnownList(row,fromMap,false)}
            control("Search known-good / aliases"){productionBrowseKnownList(row,fromMap,true)}
        }
        control("Select provider location"){productionBrowseProviderList(row,fromMap)}
        control("Custom location / map"){productionMapRequested=true;reviewPicker(row)}
        control("Paste coordinates"){productionMapRequested=true;reviewManual(row)}
        if(productionBrowseCanRead)control("Search MassGIS addresses"){productionBrowseSearchMassgis(row,fromMap)}
        control("Offline OsmAnd address search"){productionOfflineSearch(row)}
        control(if(LocationViewService.isReady())"Details / Location View" else "Details / Location View (Accessibility off)"){productionBrowseDetailsMenu(row,fromMap)}
        control("Provider distances / diagnostics"){productionBrowseDiagnostics(row,fromMap)}
        control("Provider marker visibility"){productionMarkerVisibility(row)}
        control(if(reviewStack)"Stacking: ON" else "Stacking: OFF"){reviewStack=!reviewStack;reviewMap(row,reviewCustom,false)}
        control("Map options"){productionBrowseMapOptions(row,fromMap)}
        if(productionCanEditDatabase)control("Open known-good database editor"){productionOpenEditor()}
        if(fromMap)control("Review controls"){productionForeground();productionPanel(row)}
        else control("Show in OsmAnd"){productionShowMapFromPanel(row)}
        control("Cancel review — return to Tasker"){productionForeground();productionFinish("cancelled","Cancelled by operator")}.setBackgroundColor(0xff963b3b.toInt())
    }

''')
# Existing legacy and full-editor UI are left intact. Reuse native context APIs only on live verifier.
replace('            reviewDismissDetails()\n            aidl.removeMapLayer(reviewSelectedLayer)\n            aidl.removeMapLayer(reviewLayer)',
        '            reviewDismissDetails()\n            if(productionMode)productionBrowseRemoveProvider()\n            aidl.removeMapLayer(reviewSelectedLayer)\n            aidl.removeMapLayer(reviewLayer)')
replace('if(pt.getString("color")=="#df4040") reviewSelectedLayer else reviewLayer,"review_"+idx,',
        'if(pt.getString("color")=="#df4040") reviewSelectedLayer else reviewLayer,if(productionMode)productionBrowseRenderId(idx)else "review_"+idx,')
replace('            if(editorMode) editorRegisterProviders(groups)\n            aidl.refreshMap()',
        '            if(editorMode) editorRegisterProviders(groups)\n            if(productionMode)runCatching{productionBrowseRegisterProviders(groups)}\n            aidl.refreshMap()')
replace('        if(editorMode) editorRemoveKnownContextButtons()\n        productionKnownGeneration++',
        '        if(editorMode) editorRemoveKnownContextButtons()\n        if(productionMode)productionBrowseRemoveKnown()\n        productionKnownGeneration++')
replace('                if(editorMode) editorRegisterMarkerLayer(layer,batch)\n                productionKnownVisible',
        '                if(editorMode) editorRegisterMarkerLayer(layer,batch)\n                if(productionMode)runCatching{productionBrowseRegisterKnown(layer,batch)}\n                productionKnownVisible')
replace('        productionContextCloseDialog();productionContextPicker=null;productionContextPreview=null;reviewMergePair=null',
        '        productionBrowseRemoveProvider();productionBrowseKnownReturn=null;productionContextCloseDialog();productionContextPicker=null;productionContextPreview=null;reviewMergePair=null')
replace('        productionForeground();productionKnownRemove()\n        try{mAidlHelper?.removeMapLayer(reviewLayer);',
        '        productionForeground();productionBrowseRemoveProvider();productionKnownRemove()\n        try{mAidlHelper?.removeMapLayer(reviewLayer);')
replace('.setMultiChoiceItems(groups.map { it.value.first().getString("label")+" ("+it.value.size+")" }.toTypedArray(),states)',
        '.setMultiChoiceItems(groups.map { (if(it.value.all{p->productionBrowseIsGis(p)})"MassGIS" else it.value.first().getString("label"))+" ("+it.value.size+")" }.toTypedArray(),states)')
# Group details: never materialize one enormous view per raw candidate even when entered from historical menu.
section('    private fun productionDetails(row:org.json.JSONObject,fromMap:Boolean) {',
        '    private fun productionLocationView(row:org.json.JSONObject,pt:org.json.JSONObject,fromMap:Boolean) {',
        '    private fun productionDetails(row:org.json.JSONObject,fromMap:Boolean) { productionBrowseDetailsMenu(row,fromMap) }\n\n')
# Add one read-only batched exact-ID lookup. Existing write/verify/backup methods byte-for-byte unchanged.
old=store.read_text()
anchor='    @Synchronized fun massgisPoint(id:Long):Suggestion?=open().use{db->'
assert old.count(anchor)==1
added='''    @Synchronized fun massgisPoints(ids:Set<Long>):List<Suggestion> =open().use{db->
        require(ids.size<=2000){"Too many MassGIS IDs"}
        ids.filter{it>0}.chunked(250).flatMap{batch->
            val args=batch.map{it.toString()}.toTypedArray()
            val marks=batch.joinToString(","){"?"}
            db.rawQuery("SELECT $columns FROM massgis m WHERE m.id IN ($marks)",args).use{readSuggestions(it)}
        }
    }
'''
news=old.replace(anchor,added+anchor)
assert news.replace(added,'')==old
store.write_text(news)
assert s.count("15.6.44")==2
p.write_text(s.replace("15.6.44","15.6.45"))
p.with_name("VerifierBrowseRules.java").write_text(Path("integration/native-editor/VerifierBrowseRules.java").read_text())
g=root/"build.gradle"; gradle=g.read_text()
assert gradle.count('versionName "15.6.44"')==1
g.write_text(gradle.replace('versionName "15.6.44"','versionName "15.6.45"'))
# Feature parity and guard assertions: must fail build if a future integration replaces the menu.
controls=s[s.index('    private fun productionControls('):s.index('    private fun productionDetails(')]
for cmd in ("Nearby MassGIS addresses","MassGIS near map center / range","Select MassGIS candidate","Nearby known-good locations","Select known good near map center","Search known-good / aliases","Select provider location","Custom location / map","Paste coordinates","Search MassGIS addresses","Offline OsmAnd address search","Details / Location View","Provider distances / diagnostics","Provider marker visibility","Stacking: ON","Map options","Open known-good database editor","Approve coordinates — return to Tasker","Cancel review — return to Tasker","View Ticket","Correct address and reverify"):
    assert cmd in controls,cmd
assert 'for(pt in pts)' not in controls and 'control("Select: "+label' not in controls
assert 'productionBrowseExtra=points.map' in members and 'row.put("points"' not in members and 'row.getJSONArray("points").put(' not in members
assert 'put("source_label",source)' in members and 'VerifierBrowseRules.sameRecord(id,v.id' in members
assert 'productionContextStore.mapAreaMassgis' in members and 'productionContextStore.massgisPoints(missing)' in members
assert 'productionContextStore.aliasFromTicket(e,ticket)' in s and 'productionFinish("database_recheck","Known-good database changed;' in s
assert 'productionContextControls(row,control,fromMap)' in controls
assert 'productionBrowseRenderGeneration++' in members and 'productionBrowseKnownMarkers[layerId]' in members
assert 'productionBrowseRemoveProvider();productionBrowseKnownReturn=null' in s
print("15.6.45 restored grouped candidate and nearby-address workflows, named exact-ID display, map range, context markers, search and display settings; guarded writer unchanged")
