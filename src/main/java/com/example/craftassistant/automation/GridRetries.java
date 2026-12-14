package com.example.craftassistant.automation;

/** A correction of a later click is not another failure of the first one. */
final class GridRetries {
    private int fewestQueued=Integer.MAX_VALUE, attempts, bestFilled;

    boolean allow(int queued) {
        if(queued<fewestQueued){
            fewestQueued=queued;
            attempts=0;
        }
        return queued==fewestQueued && ++attempts<=2;
    }
    boolean advanced(int filled) {
        if(filled<=bestFilled)return false;
        bestFilled=filled;
        return true;
    }
    void newSequence(){fewestQueued=Integer.MAX_VALUE;attempts=0;}
    void reset(){newSequence();bestFilled=0;}
}
