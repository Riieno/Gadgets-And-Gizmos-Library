package com.rieno.gadgetsandgizmos.lib.tutorial;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public final class TutorialSetupQueueChecks{
    private TutorialSetupQueueChecks(){}
    public static void run(){
        var queue = new TutorialSetupQueue(100);
        var open = new GuidedTutorial.Setup("click", "draw/open", "");
        var tab = new GuidedTutorial.Setup("click", "draw/tab", "");
        var text = new GuidedTutorial.Setup("type", "", "example");
        var rendered = new HashSet<String>();
        var applied = new ArrayList<String>();
        queue.begin(List.of(open, tab, text));
        queue.advance(0, action -> rendered.contains(action.target()), action -> applied.add(action.target()));
        check(queue.pending() && applied.isEmpty(), "Painted controls wait for their first render");
        rendered.add("draw/open");
        queue.advance(10, action -> rendered.contains(action.target()), action -> applied.add(action.target()));
        check(applied.equals(List.of("draw/open")) && queue.current().equals(tab), "Only one action runs per rendered frame");
        rendered.clear();
        queue.advance(20, action -> rendered.contains(action.target()), action -> applied.add(action.target()));
        check(applied.size() == 1, "The next tab waits for its own screen to render");
        rendered.add("draw/tab");
        queue.advance(30, action -> rendered.contains(action.target()), action -> applied.add(action.target()));
        queue.advance(40, action -> true, action -> applied.add(action.type()));
        check(!queue.pending() && queue.failed() == 0 && applied.equals(List.of("draw/open", "draw/tab", "type")), "Screen navigation preserves action order");
        queue.begin(List.of(open, text));
        queue.advance(0, action -> false, action -> true);
        queue.advance(100, action -> false, action -> true);
        check(!queue.pending() && queue.failed() == 2, "Unavailable controls time out and stop subsequent typing");
        queue.begin(List.of(open, text));
        queue.advance(0, action -> true, action -> false);
        check(!queue.pending() && queue.failed() == 2, "Failed actions stop the sequence");
        queue.begin(List.of(open));
        queue.clear();
        check(!queue.pending() && queue.failed() == 0, "Reset or cancellation clears queued actions and failures");
        queue.begin(List.of(open));
        queue.advance(0, action -> true, action -> { queue.clear(); return true; });
        check(!queue.pending() && queue.failed() == 0, "Cancellation during a screen transition does not consume a replacement sequence");
        System.out.println("Tutorial setup queue checks passed");
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); }
}
