from pathlib import Path
import re

root=Path("source/osmand-api-demo-master/OsmAnd-api-sample/app")
p=root/"src/main/java/net/osmand/osmandapidemo/MainActivity.kt"
g=root/"build.gradle"
s=p.read_text()
original=s
# Only the display count changes. Keep the full list for search/identity matching.
assert 'p.aliases.size+" aliases"' in s, "Nearby list count missing"
assert '${p.aliases.size} aliases' in s, "Search list count missing"
assert 'e.aliases.size+" aliases"' in s, "Editor list count missing"
lines=s.splitlines(keepends=True)
changed=0
for i,line in enumerate(lines):
    if "aliases" not in line.lower(): continue
    if "p.aliases.size" not in line and "e.aliases.size" not in line: continue
    assert any(x in line for x in ('" aliases"', ' aliases"', 'Aliases (', 'aliases (', 'aliases)')), line
    updated=line.replace("p.aliases.size","p.aliases.count{it!=p.address}").replace("e.aliases.size","e.aliases.count{it!=e.address}")
    if "Aliases (" in line:
        updated=updated.replace('p.aliases.joinToString("\\n")','p.aliases.filter{it!=p.address}.ifEmpty{listOf("None")}.joinToString("\\n")')
    lines[i]=updated
    changed+=1
assert changed>=4, changed
s="".join(lines)
assert 'p.aliases.size+" aliases"' not in s and '${p.aliases.size} aliases' not in s and 'e.aliases.size+" aliases"' not in s
assert 'val alt=e.aliases.filter{it!=e.address}' in s
# Draft aliases are already alternate aliases. Preserve their exact handling.
assert s.count('draft.aliases.size')==original.count('draft.aliases.size')
# Preserve identity/search and the full stored alias collection.
assert s.count('p.aliases.joinToString(" ")')==original.count('p.aliases.joinToString(" ")')
assert s.count("15.6.49")==2
p.write_text(s.replace("15.6.49","15.6.50"))
gradle=g.read_text()
assert gradle.count('versionName "15.6.49"')==1
gradle=gradle.replace('versionName "15.6.49"','versionName "15.6.50"')
gradle,n=re.subn(r'(?m)^(\\s*versionCode\\s+)(?:100)\\s*$',r'\\g<1>101',gradle)
assert n==1, "Expected existing versionCode 100"
g.write_text(gradle)
print("15.6.50: primary excluded from",changed,"alias displays; search and identity unchanged")
