"""Add a standalone SQLite+OsmAnd search to exact Location Manager 15.6.53."""
from pathlib import Path
import shutil,re
source=Path("source/osmand-api-demo-master/OsmAnd-api-sample/app")
p=source/"src/main/java/net/osmand/osmandapidemo/MainActivity.kt"
here=Path(__file__).parent
s=p.read_text()
assert s.count("private fun experimentalSearchDialog()")==1
# Existing menu entry opens new search. Keep original function and Notes-picker
# workflow reachable via the new dialog's Legacy test button.
s=s.replace("private fun experimentalSearchDialog()","private fun legacyTextExperimentalSearchDialog()",1)
# The generated indent is stable but check via explicit scoped replacement.
start=s.index("private fun handleKnownFolderResult(")
end=s.index("private fun legacyTextExperimentalSearchDialog(",start)
block=s[start:end]
assert block.count("experimentalSearchDialog()")==1
s=s[:start]+block.replace("experimentalSearchDialog()","legacyTextExperimentalSearchDialog()",1)+s[end:]
needle="    private fun legacyTextExperimentalSearchDialog()"
assert s.count(needle)==1
s=s.replace(needle,(here/"CombinedSearchMembers.kt").read_text()+"\n"+needle,1)
pattern=r'(override\s+fun\s+onActivityResult\s*\(\s*(\w+)\s*:\s*Int\s*,\s*(\w+)\s*:\s*Int\s*,\s*(\w+)\s*:\s*(?:android\.content\.)?Intent\??\s*\)\s*\{)'
def inject(m):
    return m[1]+f"\n        if ({m[2]} == 1561) {{ combinedSearchFileResult({m[3]}, {m[4]}); return }}"
assert not re.search(r'\b1561\b',s[:s.index("private fun experimentalSearchDialog()")])
s,n=re.subn(pattern,inject,s,count=1);assert n==1
assert s.count("15.6.53")==2
s=s.replace("15.6.53","15.6.54")
p.write_text(s)
g=source/"build.gradle";t=g.read_text();assert t.count('versionName "15.6.53"')==1
g.write_text(t.replace('versionName "15.6.53"','versionName "15.6.54"'))
for filename in ("OfflineSearchRules.java","CombinedSearchCatalog.kt"):
    shutil.copyfile(here/filename,p.with_name(filename))
print("15.6.54: combined standalone offline search, legacy test retained; production editor and verifier unchanged")
