package com.example.craftassistant.automation;

/** A client prediction or an intermediate slot update is not a receipt. */
final class ResultWindow {
    private long observed;
    private int ticks;
    void reset(){ticks=0;observed=0;}
    boolean ready(boolean settled,long gained,int required){
        if(!settled || gained<=0){reset();return false;}
        if(gained!=observed){observed=gained;ticks=0;}
        return ++ticks>=required;
    }
}
