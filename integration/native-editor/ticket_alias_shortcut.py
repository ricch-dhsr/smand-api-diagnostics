"""15.6.52: one-tap keep ticket alias, with an accurate unsaved alias preview."""
from pathlib import Path
import sys

root=Path(sys.argv[1]) if len(sys.argv)>1 else Path("source")
m=next(root.rglob("MainActivity.kt"))
s=m.read_text()
base=s
def change(old,new):
    global s
    assert s.count(old)==1,(old[:120],s.count(old))
    s=s.replace(old,new,1)

change('    private var productionSelection:ReviewedSelection?=null', '''    // The save path already includes the original ticket when corrected is false.
    // Keep that implicit alias separate from manually editable draft aliases.
    private fun ReviewedSelection.previewAliases(raw:String):List<String> =
        (aliases+(if(corrected==false&&raw!=primary)listOf(raw)else emptyList())).filter{it!=primary}.distinct()
    private fun ReviewedSelection.keepOriginalTicketAlias(raw:String){
        aliases.removeAll{it==raw}
        corrected=false
    }
    private var productionSelection:ReviewedSelection?=null''')
change('title:String,base:String,apply:(String)->Unit){',
       'title:String,base:String,primaryEdit:Boolean=false,apply:(String)->Unit){')
change('if(!ReviewedSelectionRules.validText(a)||a==draft.primary||a in draft.aliases)',
       'if(!ReviewedSelectionRules.validText(a)||a==draft.primary||a in draft.aliases||(!primaryEdit&&a in draft.previewAliases(row.getString("address"))))')
change('productionSelectionInput(row,draft,fromMap,"Primary address",draft.primary){',
       'productionSelectionInput(row,draft,fromMap,"Primary address",draft.primary,primaryEdit=true){')
change('''        panel.addView(productionMenuHeading("Alternate aliases (${draft.aliases.size})"))
        command("Add alias")''','''        if(draft.primary!=raw&&draft.corrected!=false)
            command("Keep proposed primary + add original ticket as alias"){draft.keepOriginalTicketAlias(raw);reopen()}
        panel.addView(productionMenuHeading("Alternate aliases (${draft.previewAliases(raw).size})"))
        if(draft.corrected==false&&raw!=draft.primary&&raw !in draft.aliases)
            line(raw+" (original ticket alias)")
        command("Add alias")''')
change('false->"Keep ticket address as alias (only if same delivery identity)"','false->"Original ticket will be saved as an alias • primary and coordinates unchanged"')
change('"Keep ticket address as alias" to {draft.corrected=false;reopen()}','"Keep ticket address as alias" to {draft.keepOriginalTicketAlias(raw);reopen()}')
change('control("Edit primary / aliases ("+draft.aliases.size+")")','control("Edit primary / aliases ("+draft.previewAliases(row.getString("address")).size+")")')

# Guard the existing transaction, provider selection, and lifecycle against accidental edits.
for begin,end in [
    ('    private fun productionSelectionSave(', '    private fun productionControls('),
    ('    private fun productionSelectionOnMap(', '    private fun productionSelectionInput('),
]:
    def section(text):
        start=text.index(begin)
        return text[start:text.index(end,start+len(begin))]
    assert section(s)==section(base),begin
assert s.count('draft.keepOriginalTicketAlias(raw);reopen()')==2
assert s.count('draft.previewAliases(')==3
assert 'draft.corrected=true;draft.aliases.remove(raw);reopen()' in s
assert 'primaryEdit=true' in s
# Preserve the transaction, validation and correlated Tasker response unchanged.
assert 'productionContextStore.addReviewedSelection(primary,aliases,raw,corrected,lat,lon,productionRequestId,source)' in s
assert 'correctedAddress=if(corrected)primary else null,selectionId=id' in s
assert 'draft.point!==reviewCustom' in s
# The prior build transform supplies both visible version labels and Gradle's versionName.
g=next((p for p in m.parents if (p/'build.gradle').exists()),None)
if g is not None:
    assert s.count("15.6.51")==2,s.count("15.6.51")
    s=s.replace("15.6.51","15.6.52")
    gradle=g/'build.gradle'
    t=gradle.read_text()
    assert t.count('versionName "15.6.51"')==1
    gradle.write_text(t.replace('versionName "15.6.51"','versionName "15.6.52"'))
m.write_text(s)
print("Ticket alias shortcut, accurate pending alias preview, unchanged save path.")
