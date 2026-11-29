package com.rieno.gadgetsandgizmos.lib.tutorial;
import java.util.Objects;
import java.util.function.Predicate;
// Mandatory steps can only advance when every condition passes in the sandbox. Steps the shown test rejects when the
// tutorial starts, such as ones gated on a config option, are skipped both ways and left out of the position and count.
public final class TutorialProgress{
    private final GuidedTutorial tutorial;
    private final boolean[] shown;
    private int index;
    public TutorialProgress(GuidedTutorial tutorial){ this(tutorial, step -> true); }
    public TutorialProgress(GuidedTutorial tutorial, Predicate<GuidedTutorial.Step> shows){
        this.tutorial = Objects.requireNonNull(tutorial);
        shown = new boolean[tutorial.steps().size()];
        for(int idx = 0; idx < shown.length; idx++) shown[idx] = shows.test(tutorial.steps().get(idx));
        index = forward(0);
    }
    // Position of the current step among the shown steps
    public int index(){
        int res = 0;
        for(int idx = 0; idx < Math.min(index, shown.length); idx++) if(shown[idx]) res++;
        return res;
    }
    // Number of shown steps
    public int count(){
        int res = 0;
        for(boolean val : shown) if(val) res++;
        return res;
    }
    public boolean complete(){ return index >= shown.length; }
    public GuidedTutorial.Step step(){ return tutorial.steps().get(Math.min(index, shown.length - 1)); }
    public boolean ready(Predicate<GuidedTutorial.Requirement> test){ return !complete() && step().require().stream().allMatch(test); }
    public boolean next(Predicate<GuidedTutorial.Requirement> test){
        if(!ready(test)) return false;
        index = forward(index + 1);
        return true;
    }
    // Return to the previous explanation without undoing sandbox changes
    public boolean back(){
        for(int idx = Math.min(index, shown.length) - 1; idx >= 0; idx--){
            if(!shown[idx]) continue;
            index = idx;
            return true;
        }
        return false;
    }
    private int forward(int from){
        int idx = from;
        while(idx < shown.length && !shown[idx]) idx++;
        return idx;
    }
}
