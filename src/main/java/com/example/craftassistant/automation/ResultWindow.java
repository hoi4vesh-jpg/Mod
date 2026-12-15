package com.example.craftassistant.automation;

/** Consecutive observations of one receipt. A refilled grid and an empty
 * result are distinct states, even if the output count has not changed. */
final class ResultWindow {
    private long observed, grid;
    private int ticks;
    void reset(){ticks=0;observed=grid=0;}
    boolean residue(boolean valid,long gained,int required){return observe(valid,gained,-1,required);}
    boolean ready(boolean settled,long gained,int required){
        return observe(settled,gained,0,required);
    }
    boolean refilled(long gained,long expected,long nextBatch,int required){
        return observe(gained==expected && nextBatch>0 && nextBatch<=64,gained,nextBatch,required);
    }
    private boolean observe(boolean valid,long gained,long nextBatch,int required){
        if(!valid || gained<=0){reset();return false;}
        if(gained!=observed || grid!=nextBatch){observed=gained;grid=nextBatch;ticks=0;}
        return ++ticks>=required;
    }
}
