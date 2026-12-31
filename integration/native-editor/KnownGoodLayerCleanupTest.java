package main.java.net.osmand.osmandapidemo;

import java.util.*;
public final class KnownGoodLayerCleanupTest {
    private static String id(int generation, int batch) {
        return "production_known_12345678-1234-1234-1234-123456789abc_" + generation + "_" + batch;
    }
    private static int checks;
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        ++checks;
    }
    private static final class Fake implements KnownGoodLayerCleanup.Operations {
        Set<String> remote = new LinkedHashSet<>(), recorded = new LinkedHashSet<>(), fail = new HashSet<>();
        boolean online = true, addAllowed = true, forgetAllowed = true;
        boolean disconnectAfterAdd = false;
        List<String> calls = new ArrayList<>();
        public boolean connected() { return online; }
        public boolean remove(String s) {
            calls.add("remove:" + s);
            return online && !fail.contains(s) && remote.remove(s);
        }
        public boolean addEmpty(String s) {
            calls.add("empty:" + s);
            if (!online || !addAllowed) return false;
            remote.add(s);
            if (disconnectAfterAdd) online = false;
            return true;
        }
        public boolean forget(String s) {
            calls.add("forget:" + s);
            return forgetAllowed && recorded.remove(s);
        }
    }
    public static void main(String[] ignored) {
        String a=id(1,0), b=id(2,0), c=id(3,0), provider="review_provider_123", road="temporary_location_view";
        Fake f = new Fake(); f.remote.addAll(Arrays.asList(a,b,provider,road)); f.recorded.addAll(Arrays.asList(a,b,c));
        Set<String> sweep=KnownGoodLayerCleanup.targets(Arrays.asList(b,b),Arrays.asList(a,b,c,provider,road),true);
        check(sweep.equals(new LinkedHashSet<>(Arrays.asList(b,a,c))), "deduplicate current and registered stale, current first");
        KnownGoodLayerCleanup.Result r=KnownGoodLayerCleanup.clear(sweep,f);
        check(r.pending.isEmpty(), "successful stale recovery including absent ID");
        check(r.acknowledged==3&&r.attempted==3,"all removals acknowledged");
        check(f.remote.equals(new LinkedHashSet<>(Arrays.asList(provider,road))),"unrelated providers and navigation layers untouched");
        check(f.recorded.isEmpty(),"all acknowledged registry entries removed");
        check(f.calls.contains("empty:"+c),"already absent layer received empty-add/remove handshake");
        check(!f.calls.contains("empty:"+a),"normal removal doesn't re-add layer");
        check(f.calls.indexOf("forget:"+c)>f.calls.lastIndexOf("remove:"+c),"forget only after removal");
        check(KnownGoodLayerCleanup.targets(Arrays.asList(b),Arrays.asList(a,c),false).equals(Collections.singleton(b)),"retired activity only removes own in-memory layers");
        check(KnownGoodLayerCleanup.targets(Arrays.asList("production_known_not_owned",road),Arrays.asList(provider,null),true).isEmpty(),"reject unrecognized IDs");
        f=new Fake();f.remote.add(a);f.recorded.add(a);f.online=false;
        r=KnownGoodLayerCleanup.clear(Arrays.asList(a),f);
        check(r.pending.contains(a)&&f.calls.isEmpty(),"disconnected: no calls and pending retained");
        f.online=true;r=KnownGoodLayerCleanup.clear(r.pending,f);
        check(r.pending.isEmpty()&&!f.remote.contains(a),"retry after reconnect");
        f=new Fake();f.remote.add(a);f.recorded.add(a);f.fail.add(a);
        r=KnownGoodLayerCleanup.clear(Arrays.asList(a),f);
        check(r.pending.contains(a)&&f.recorded.contains(a),"AIDL rejection retains ID and reports pending");
        check(!f.calls.contains("forget:"+a),"never forget rejected removal");
        f.fail.clear();r=KnownGoodLayerCleanup.clear(r.pending,f);
        check(r.pending.isEmpty()&&!f.remote.contains(a),"retry after rejection");
        f=new Fake();f.recorded.add(b);f.addAllowed=false;
        r=KnownGoodLayerCleanup.clear(Arrays.asList(b),f);
        check(r.pending.contains(b)&&f.recorded.contains(b),"false/false ambiguous: don't infer absence");
        f=new Fake();f.recorded.add(b);f.disconnectAfterAdd=true;
        r=KnownGoodLayerCleanup.clear(Arrays.asList(b),f);
        check(r.pending.contains(b)&&f.recorded.contains(b),"disconnect between empty add and remove retained");
        f.online=true;f.disconnectAfterAdd=false;r=KnownGoodLayerCleanup.clear(r.pending,f);
        check(r.pending.isEmpty(),"reconnect clears empty recovery layer");
        f=new Fake();f.recorded.add(a);f.remote.add(a);f.forgetAllowed=false;
        r=KnownGoodLayerCleanup.clear(Arrays.asList(a),f);
        check(r.pending.contains(a),"failed persistence leaves retry pending");
        f.forgetAllowed=true;r=KnownGoodLayerCleanup.clear(r.pending,f);
        check(r.pending.isEmpty(),"persistence recovery");
        f=new Fake();for(int i=0;i<70;i++){f.recorded.add(id(4,i));f.remote.add(id(4,i));}
        r=KnownGoodLayerCleanup.clear(new ArrayList<>(f.recorded),f);
        check(r.attempted==64&&r.pending.size()==6,"bounded legacy cleanup");
        r=KnownGoodLayerCleanup.clear(r.pending,f);
        check(r.pending.isEmpty()&&f.remote.isEmpty(),"remaining abandoned layers recovered");
        System.out.println(checks+" known-good cleanup regression checks passed");
    }
}
