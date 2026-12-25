#!/usr/bin/env python3
"""Host checks for actual Tasker fresh AI preflight/pairing and photo confirmation guard."""
from pathlib import Path
import subprocess,tempfile,re
here=Path(__file__).parent
prep=(here/"Prepare_Fresh_AI_Tickets.java.txt").read_text()
post=(here/"Verify_Fresh_AI_Pairs.java.txt").read_text()
main=(here/"Initial_Save_AI_Integration_v1.0-pre6.java.txt").read_text()
photo=(here/"Photo_Review_TEST.java.txt").read_text()
gemini=(here/"Fresh_Gemini_OCR.java.txt").read_text()
helper=prep[prep.index("String reviewVar("):prep.index('tasker.setVariable("ai_test_pair_ok"')]
setup=prep[prep.index('tasker.setVariable("ai_test_pair_ok"'):]
validate=post[post.index('tasker.setVariable("ai_test_pair_ok"'):]
pair=main[main.index("String reviewPairValue("):main.index("File reviewPairedImage(")]
guard=main[main.index('    if(fresh) {\n        if(!"true".equals'):main.index('    if(input.length()==0||route.length()==0)')]
prefix=r'''
import java.io.*;
import java.util.*;
import java.nio.file.*;
class FreshAITest {
    static class JavaCodeException extends Exception {JavaCodeException(String s){super(s);}}
    static class Tasker {
        Map<String,String> vars=new HashMap<>();
        String getVariable(String n){return vars.get(n);}
        void setVariable(String n,String v){vars.put(n,v);}
        void setVariable(String n,String[] rows){for(int i=0;i<rows.length;i++)vars.put(n+(i+1),rows[i]);}
    }
    Tasker tasker=new Tasker();
    static class JSONArray {
        static final Map<String,List<String>> saved=new HashMap<>();
        List<String> v=new ArrayList<>();
        JSONArray(){}
        JSONArray(String s){v=new ArrayList<>(saved.get(s));}
        JSONArray put(String x){v.add(x);return this;}
        int length(){return v.size();}
        String getString(int i){return v.get(i);}
        public String toString(){String k="test"+saved.size();saved.put(k,new ArrayList<>(v));return k;}
    }
'''
suffix=r'''
    interface Trial{void run()throws Exception;}
    void reject(Trial t,String why)throws Exception{try{t.run();}catch(Exception e){return;}throw new AssertionError(why);}
    void ok(boolean c,String why){if(!c)throw new AssertionError(why);}
    void run(File root)throws Exception{
        File folder=new File(root,"Sample route");ok(folder.mkdir(),"folder");
        File a=new File(folder,"002.jpg"),b=new File(folder,"001.jpg");
        Files.write(a.toPath(),new byte[]{1});Files.write(b.toPath(),new byte[]{2});
        tasker.setVariable("manual_review_route_name","Sample route");
        tasker.setVariable("ai_test_ticket_root",root.getAbsolutePath());
        setup();
        String files=b.getCanonicalPath()+"\n"+a.getCanonicalPath();
        ok(tasker.getVariable("ai_expected_files").equals(files),"real AI filename order");
        ok(tasker.getVariable("par1").equals(folder.getCanonicalPath()),"exact folder");
        String addr="100 Example Rd, Athol, MA\n200 Test St, Orange, MA";
        tasker.setVariable("ticket_files",files);tasker.setVariable("ticket_addrs",addr);
        tasker.setVariable("return","```\n"+addr+"\n```");
        verify();
        ok("true".equals(tasker.getVariable("ai_test_pair_ok")),"actual pair accepted");
        reject(()->reviewed("Sample route"),"explicit photo review required");
        tasker.setVariable("ai_photo_review_result","done");
        tasker.setVariable("ticket_aborted","false");
        tasker.setVariable("ticket_addrs2","202 Test St, Orange, MA");
        ok(reviewed("Sample route").equals("100 Example Rd, Athol, MA\n202 Test St, Orange, MA"),"photo correction preserved");
        tasker.setVariable("ticket_files1",a.getCanonicalPath());
        reject(()->reviewed("Sample route"),"changed original ticket order");
        tasker.setVariable("ticket_files1",b.getCanonicalPath());
        tasker.setVariable("ticket_addrs2","202 Test St, Orange, MA •42.5,-72.3");
        reject(()->reviewed("Sample route"),"AI coordinate injection");
        tasker.setVariable("ticket_files",a.getCanonicalPath()+"\n"+b.getCanonicalPath());
        reject(()->verify(),"reordered AI ticket pair");
        tasker.setVariable("ticket_files",files);
        tasker.setVariable("return","error: provider failed");
        reject(()->verify(),"failed AI output");
        System.out.println("PASS fresh AI folder, ordering, pair count, corrected address, explicit review, mismatched ticket and failed OCR guards");
    }
    public static void main(String[] args)throws Exception{new FreshAITest().run(new File(args[0]));}
}
'''
test=prefix+helper+pair+"String setup()throws Exception{"+setup+"}\nString verify()throws Exception{"+validate+"}\nString reviewed(String route)throws Exception{boolean fresh=true;JSONArray rawOcr=null;String input=\"\";"+guard+"return input;}\n"+suffix
with tempfile.TemporaryDirectory() as td:
    p=Path(td)/"FreshAITest.java"; p.write_text(test)
    subprocess.run(["java",str(p),td],check=True)
assert photo.count('dialogDoneSignal.onSuccess("done");')==1
assert 'onActivityPaused(Activity a)' in photo and 'dialogDoneSignal.onSuccess("abort");' in photo
assert 'tasker.getVariable("Gemini_API_Key")' in gemini
assert '%Gemini_API_Key' not in gemini
assert 'Oil_Route_Manual_Integration_Test.sqlite' in main and 'requireFixture(db)' in main
assert '("initial_save_test".equals(mode)||fresh)?String.valueOf(i+1)' in main
assert 'if(bullet>=0&&"initial_save_test".equals(mode))' in main
