package main.java.net.osmand.osmandapidemo;

/** Pure decision table for the main-thread editor -> verifier handoff. */
final class EditorHandoffRules {
    static final int ASK=0, FINISH_EDIT=1, DISCARD=2;
    enum Step { WAIT_BUSY, WAIT_WORKER, ASK_OPERATOR, WAIT_OPERATOR, CLOSE_EDITOR, CONTINUE, RECHECK }
    static Step next(boolean closed, boolean workerStopped, boolean busy, boolean pending,
                     boolean changed, int choice) {
        if (closed) {
            if (!workerStopped) return Step.WAIT_WORKER;
            return changed ? Step.RECHECK : Step.CONTINUE;
        }
        if (busy) return Step.WAIT_BUSY;
        if (!pending || choice==DISCARD) return Step.CLOSE_EDITOR;
        return choice==FINISH_EDIT ? Step.WAIT_OPERATOR : Step.ASK_OPERATOR;
    }
    public static void main(String[] args) {
        int n=0;
        for(boolean closed:new boolean[]{false,true})
        for(boolean stopped:new boolean[]{false,true})
        for(boolean busy:new boolean[]{false,true})
        for(boolean pending:new boolean[]{false,true})
        for(boolean changed:new boolean[]{false,true})
        for(int choice:new int[]{ASK,FINISH_EDIT,DISCARD}) {
            Step s=next(closed,stopped,busy,pending,changed,choice);
            if(closed) {
                if(s!=(stopped?(changed?Step.RECHECK:Step.CONTINUE):Step.WAIT_WORKER))throw new AssertionError("worker/close state");
            }else if(busy) {
                if(s!=Step.WAIT_BUSY)throw new AssertionError("busy editor must not close");
            }else if(pending&&choice!=DISCARD) {
                if(s!=(choice==ASK?Step.ASK_OPERATOR:Step.WAIT_OPERATOR))throw new AssertionError("dirty editor must not close");
            }else if(s!=Step.CLOSE_EDITOR) throw new AssertionError("idle/discard closure");
            n++;
        }
        System.out.println("Editor handoff: "+n+" decision-table cases passed");
    }
}
