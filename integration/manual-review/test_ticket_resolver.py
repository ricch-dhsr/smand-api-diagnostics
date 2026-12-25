#!/usr/bin/env python3
"""Run exact v0.2 resolver methods under the JDK, with a minimal Tasker variable stub."""
from pathlib import Path
import tempfile
import subprocess

script = Path(__file__).with_name('Tasker_Manual_Address_Review_v0.2.java.txt').read_text()
methods = script[script.index('String reviewVar('):script.index('/* Output is a correlated decision only;')]
assert 'File reviewNamedImage' in methods
prefix = '''import java.io.File;
import java.nio.file.Files;
import java.util.*;
class TicketResolverTest {
    static class TaskerStub {
        Map<String,String> values = new HashMap<>();
        String getVariable(String name) { return values.get(name); }
    }
    TaskerStub tasker=new TaskerStub();
'''
suffix = '''
    void check(boolean value,String name) { if(!value) throw new AssertionError(name); }
    interface Check { void run() throws Exception; }
    void reject(Check callback,String name) throws Exception { try { callback.run(); } catch(Exception e) { return; } throw new AssertionError("Did not reject: "+name); }
    void run(File root) throws Exception {
        String route="Test AM o_tickets 1-2-26";
        File folder=new File(root,route); check(folder.mkdir(),"create folder");
        File a=new File(folder,"003_220 Neilson Road New Salem.jpg"); Files.write(a.toPath(),new byte[]{1});
        check(reviewRouteFolder(route,root.getPath(),"","").equals(folder.getCanonicalFile()),"exact folder");
        check(reviewRouteFolder(route,"",route,folder.getPath()).equals(folder.getCanonicalFile()),"active folder");
        check(reviewNamedImage(folder.getCanonicalFile(),"220 Neilson Rd, New Salem, MA 01355").equals(a.getCanonicalFile()),"normalized suffix");
        check(reviewNamedImage(folder.getCanonicalFile(),"220 Neilson Rd, Orange, MA") == null,"different town rejected");
        reject(()->reviewRouteFolder("../outside",root.getPath(),"",""),"path traversal");
        File duplicate=new File(folder,"004_220 Neilson Rd New Salem.jpeg"); Files.write(duplicate.toPath(),new byte[]{2});
        reject(()->reviewNamedImage(folder.getCanonicalFile(),"220 Neilson Rd New Salem"),"duplicate address");
        check(duplicate.delete(),"delete duplicate");
        duplicate=new File(folder,"003_Other Address.jpg"); Files.write(duplicate.toPath(),new byte[]{2});
        reject(()->reviewNamedImage(folder.getCanonicalFile(),"220 Neilson Rd New Salem"),"duplicate number");
        check(duplicate.delete(),"delete other");
        File plain=new File(folder,"001.jpg"); Files.write(plain.toPath(),new byte[]{3});
        check(reviewNamedImage(folder.getCanonicalFile(),"45 Elm Street New Salem") == null,"no unsafe number fallback");
        tasker.values.put("ticket_addrs","45 Elm Street, New Salem, MA\\n220 Neilson Road, New Salem, MA");
        tasker.values.put("ticket_files1",plain.getAbsolutePath()); tasker.values.put("ticket_files2",a.getAbsolutePath());
        check(reviewPairedImage(folder.getCanonicalFile(),route,"45 Elm St New Salem",1,route,folder.getPath()).equals(plain.getCanonicalFile()),"active pair index");
        check(reviewPairedImage(folder.getCanonicalFile(),route,"45 Elm St New Salem",0,route,folder.getPath()).equals(plain.getCanonicalFile()),"unique active pair");
        reject(()->reviewPairedImage(folder.getCanonicalFile(),route,"45 Elm St New Salem",2,route,folder.getPath()),"mismatched index");
        reject(()->reviewPairedImage(folder.getCanonicalFile(),route,"45 Elm St New Salem",1,"Other",folder.getPath()),"stale active route");
        File outside=new File(root,"outside.jpg"); Files.write(outside.toPath(),new byte[]{4});
        tasker.values.put("ticket_files1",outside.getAbsolutePath());
        reject(()->reviewPairedImage(folder.getCanonicalFile(),route,"45 Elm St New Salem",1,route,folder.getPath()),"outside route");
        System.out.println("Ticket resolver tests passed: exact folder, address key, missing or duplicate name, duplicate number, active pair, stale index and outside folder");
    }
    public static void main(String[] args) throws Exception { new TicketResolverTest().run(new File(args[0])); }
}
'''
with tempfile.TemporaryDirectory() as td:
    p=Path(td); java=p/'TicketResolverTest.java'; java.write_text(prefix+methods+suffix)
    subprocess.run(['java',str(java),str(p)],check=True)
