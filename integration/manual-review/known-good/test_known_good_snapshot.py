#!/usr/bin/env python3
"""Compile the actual JVM-compatible reference parser/planner and exercise bounded layers."""
from pathlib import Path
import subprocess,tempfile
source=Path(__file__).with_name("KnownGoodReferenceSnapshot.java")
test=r'''
package main.java.net.osmand.osmandapidemo;
import java.io.*;
import java.net.URLEncoder;
import java.util.*;
public class KnownGoodSnapshotTest {
 static final String ID="test-request-00000001";
 static void check(boolean yes,String name){if(!yes)throw new AssertionError(name);}
 static void reject(String s,int n,String name)throws Exception{
  try{KnownGoodReferenceSnapshot.read(new StringReader(s),ID,n);}catch(IOException e){return;}
  throw new AssertionError("did not reject "+name);
 }
 static String data(int n)throws Exception {
  StringBuilder b=new StringBuilder("KGR1\t"+ID+"\t"+n+"\n");
  for(int i=1;i<=n;i++){
   // First three locations are co-located / within 5 meters, remainder spread out.
   double lat=i<=3?42.5:42.51+(i%500)*0.0003,lon=i<=3?-72.3+(i-1)*0.000005:-72.4+(i/500)*0.003;
   b.append(i+"\t"+lat+"\t"+lon+"\t"+URLEncoder.encode("Test #"+i+" Road, New Salem, MA + &","UTF-8")+"\tManual\t2026-12-25\tAlias%7Cname\n");
  }
  return b.toString();
 }
 public static void main(String[] args)throws Exception {
  String s=data(2240);
  List<KnownGoodReferenceSnapshot.Point> pts=KnownGoodReferenceSnapshot.read(new StringReader(s),ID,2240);
  check(pts.size()==2240,"all locations retained");
  check(pts.get(0).address.equals("Test #1 Road, New Salem, MA + &"),"address exact");
  check(pts.get(0).aliases.equals(List.of("Alias|name"))&&pts.get(0).verifiedBy.equals("Manual"),"read-only aliases and verification metadata");
  for(boolean stack:new boolean[]{true,false}){
   List<KnownGoodReferenceSnapshot.Batch> batches=KnownGoodReferenceSnapshot.batches(pts,stack,5);
   Set<Long> ids=new HashSet<>();int members=0,groups=0;
   for(KnownGoodReferenceSnapshot.Batch b:batches){
    check(b.members<=KnownGoodReferenceSnapshot.MAX_BATCH_MEMBERS,"bounded Binder batch");members+=b.members;
    for(KnownGoodReferenceSnapshot.Group g:b.groups){groups++;for(KnownGoodReferenceSnapshot.Point p:g.points)check(ids.add(p.id),"duplicate ID");}
   }
   check(members==2240&&ids.size()==2240,"no dropped references");
   check(stack?groups<2240:groups==2240,"stack switch");
  }
  reject(s.replaceFirst(ID,"different-request-0001"),2240,"request mismatch");
  reject(s,2239,"count mismatch");
  reject("KGR1\t"+ID+"\t2\n1\t42.5\t-72.3\tA\tManual\t\t\n",2,"truncated");
  reject("KGR1\t"+ID+"\t2\n1\t42.5\t-72.3\tA\tManual\t\t\n1\t42.5\t-72.3\tB\tManual\t\t\n",2,"duplicate id");
  reject("KGR1\t"+ID+"\t1\n1\tNaN\t-72.3\tA\tManual\t\t\n",1,"NaN");
  reject("KGR1\t"+ID+"\t1\n1\t42.5\t-72.3\tA%0AB\tManual\t\t\n",1,"newline");
  reject("KGR1\t"+ID+"\t0\n1\t42.5\t-72.3\tA\tManual\t\t\n",0,"trailing row");
  reject("KGR1\t"+ID+"\t1\n1\t42.5\t-72.3\t"+"x".repeat(40000),1,"overlong row");
  // All-pairs rule: A--B 4m, B--C 4m, A--C 8m must not be one stack.
  String chain="KGR1\t"+ID+"\t3\n1\t42.5\t-72.3\tA\tManual\t\t\n2\t42.500036\t-72.3\tB\tManual\t\t\n3\t42.500072\t-72.3\tC\tManual\t\t\n";
  var chainPts=KnownGoodReferenceSnapshot.read(new StringReader(chain),ID,3);
  check(KnownGoodReferenceSnapshot.batches(chainPts,true,5).get(0).groups.size()==2,"non-transitive stacking");
  System.out.println("PASS: all 2240 reference locations retained, bounded batches, stacking, exact text and strict snapshot validation");
 }
}
'''
with tempfile.TemporaryDirectory() as td:
    p=Path(td)
    # Use the JDK source launcher (also works in runtime images without a javac executable).
    ref=source.read_text()
    imports=ref[ref.index("import java.io.BufferedReader;"):ref.index("/** Tasker-supplied")]
    klass=ref[ref.index("/** Tasker-supplied"):].replace("public final class KnownGoodReferenceSnapshot", "final class KnownGoodReferenceSnapshot", 1)
    body=test.replace("package main.java.net.osmand.osmandapidemo;", "", 1)
    body=body.replace("public class KnownGoodSnapshotTest",imports+"\npublic class KnownGoodSnapshotTest",1)
    path=p/"KnownGoodSnapshotTest.java";path.write_text(body+"\n"+klass)
    subprocess.run(["java",str(path)],check=True)
