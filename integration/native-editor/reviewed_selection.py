"""15.6.46: restore map-first address editing without changing the existing editor or ordinary approval."""
from pathlib import Path
root=Path("source/osmand-api-demo-master/OsmAnd-api-sample/app")
p=root/"src/main/java/net/osmand/osmandapidemo/MainActivity.kt"
store=p.with_name("NativeEditorStore.kt")
s=p.read_text()
def rep(old,new):
    global s
    assert s.count(old)==1,(old[:100],s.count(old))
    s=s.replace(old,new,1)
members=Path("integration/native-editor/ReviewedSelectionMembers.kt").read_text()
rep("    private fun productionControls(row:",members+"\n    private fun productionControls(row:")
rep('            reviewActive=row; reviewCustom=custom\n            productionPanel(row)','            productionSelectionOnMap(custom)\n            reviewActive=row; reviewCustom=custom\n            productionPanel(row)')
rep('''                reviewMap(row,org.json.JSONObject().put("label","Selected: Custom location").put("source_label","Manual map").put("color","#df4040").put("lat",lat).put("lon",lon),false)''','''                val next=org.json.JSONObject().put("label","Selected: Custom location").put("source_label","Manual map").put("color","#df4040").put("lat",lat).put("lon",lon)
                if(productionSelectionAdjusting)productionSelection?.point=next
                productionSelectionAdjusting=false
                reviewMap(row,next,false)''')
rep('''                reviewMap(row,reviewCustom,false)
            }
            return
        }
        if(target!=null)''','''                productionSelectionAdjusting=false
                reviewMap(row,reviewCustom,false)
            }
            return
        }
        if(target!=null)''')
rep('''if(productionMode) { productionPickerToken=null; if(!productionContextPickerFailed(row))''','''if(productionMode) { productionPickerToken=null; productionSelectionAdjusting=false; if(!productionContextPickerFailed(row))''')
rep('''            control("Pending: "+selected.getString("label")+"\\n"+productionBrowseCoords(selected)){}
            control("Approve coordinates — return to Tasker"){productionApprove(row)}.setBackgroundColor(0xff28794b.toInt())
            control("Adjust selection"){productionMapRequested=true;reviewPicker(row)}''','''            val draft=productionSelection?.takeIf{it.point===selected}
            control("Pending: "+(draft?.primary?:selected.getString("label"))+"\\n"+productionBrowseCoords(selected)){}
            control("Approve coordinates — return to Tasker"){productionApprove(row)}.setBackgroundColor(0xff28794b.toInt())
            if(productionCanEditDatabase){
                control("Edit selection"){productionSelectionEditor(row,selected,fromMap)}
                if(draft!=null)control("Edit primary / aliases ("+draft.aliases.size+")"){productionSelectionAliases(row,draft,fromMap)}
            }
            control("Adjust selection"){productionSelectionAdjusting=true;productionMapRequested=true;reviewPicker(row)}''')
rep('''        val chosen=reviewCustom ?: return
        val lat=chosen.optDouble("lat");''','''        val chosen=reviewCustom ?: return
        productionSelection?.takeIf{it.point===chosen}?.let{productionSelectionSave(row,it);return}
        val lat=chosen.optDouble("lat");''')
rep('''chosen:org.json.JSONObject?=null, correctedAddress:String?=null)''','''chosen:org.json.JSONObject?=null, correctedAddress:String?=null, selectionId:Long?=null)''')
rep('''        // RESULT_OK means a structured response was delivered, not coordinate approval.''','''        if(status=="database_recheck"&&productionSelectionCanEdit&&selectionId!=null&&selectionId>0){
            answer.putExtra("selection_identity_recheck",true).putExtra("selection_location_id",selectionId)
            if(correctedAddress!=null)answer.putExtra("corrected_address",correctedAddress)
        }
        // RESULT_OK means a structured response was delivered, not coordinate approval.''')
rep('''        productionBrowseRemoveProvider();productionBrowseKnownReturn=null;productionContextCloseDialog();''','''        productionSelection=null;productionSelectionAdjusting=false
        productionBrowseRemoveProvider();productionBrowseKnownReturn=null;productionContextCloseDialog();''')
old=store.read_text()
anchor='    @Synchronized fun add(address:String,lat:Double,lon:Double,'
assert old.count(anchor)==1
added=Path("integration/native-editor/ReviewedSelectionStore.kt").read_text()
news=old.replace(anchor,added+"\n"+anchor)
assert news.replace(added+"\n","")==old
store.write_text(news)
assert s.count("15.6.45")==2
p.write_text(s.replace("15.6.45","15.6.46"))
p.with_name("ReviewedSelectionRules.java").write_text(Path("integration/native-editor/ReviewedSelectionRules.java").read_text())
g=root/"build.gradle";gradle=g.read_text()
assert gradle.count('versionName "15.6.45"')==1
g.write_text(gradle.replace('versionName "15.6.45"','versionName "15.6.46"'))
controls=s[s.index('    private fun productionControls('):s.index('    private fun productionDetails(')]
for cmd in ("Nearby MassGIS addresses","MassGIS near map center / range","Select MassGIS candidate","Nearby known-good locations","Select known good near map center","Search known-good / aliases","Select provider location","Custom location / map","Paste coordinates","Search MassGIS addresses","Offline OsmAnd address search","Details / Location View","Provider distances / diagnostics","Provider marker visibility","Stacking: ON","Map options","Open known-good database editor","Approve coordinates — return to Tasker","Cancel review — return to Tasker","View Ticket","Correct address and reverify","Edit selection","Edit primary / aliases"):
    assert cmd in controls,cmd
for cmd in ("Address near selected point — edit before saving","Use entered address","Add alias","Rename primary (keep old as alias)","Create new alias from this address","Edit alias","Make alias primary (keep old primary as alias)","Remove alias"):
    assert cmd in members,cmd
assert 'productionContextStore.aliasFromTicket(e,ticket)' in s and 'productionFinish("database_recheck","Known-good database changed;' in s
assert 'productionSelectionSave(row,it);return' in s and 'productionFinish("approved","",chosen)' in s
assert 'selection_location_id' in s and 'write("add reviewed selection "+primary)' in added
print("15.6.46: original map-first address-entry layout and alias actions restored; 15.6.45 controls and existing write paths retained")
