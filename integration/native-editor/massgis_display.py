"""15.6.53: format uppercase MassGIS street/town fields at suggestion boundary."""
from pathlib import Path
import sys
import shutil
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path("source")
m=next(root.rglob("MainActivity.kt"))
store=m.with_name("NativeEditorStore.kt")
s=store.read_text()
old='val a=c.getString(1)+" "+c.getString(2)+(if(unit.isNotBlank())(if(site=="LEISURE WOODS"||site.contains("RIVER BEND"))" Lot " else " Unit ")+unit else "")+", "+c.getString(5)+", MA "+c.getString(6).orEmpty()'
new=old.replace('c.getString(2)','MassGisDisplayName.format(c.getString(2))').replace('c.getString(5)','MassGisDisplayName.format(c.getString(5))')
assert s.count(old)==1
store.write_text(s.replace(old,new,1))
shutil.copyfile(Path(__file__).with_name("MassGisDisplayName.java"),store.with_name("MassGisDisplayName.java"))
g=next((p for p in m.parents if (p/'build.gradle').exists()),None)
if g is not None:
    t=m.read_text()
    assert t.count('15.6.52')==2
    m.write_text(t.replace('15.6.52','15.6.53'))
    gradle=g/'build.gradle'
    t=gradle.read_text()
    assert t.count('versionName "15.6.52"')==1
    gradle.write_text(t.replace('versionName "15.6.52"','versionName "15.6.53"'))
print("MassGIS street and town suggestion capitalization only; raw data/identity/save unchanged.")
