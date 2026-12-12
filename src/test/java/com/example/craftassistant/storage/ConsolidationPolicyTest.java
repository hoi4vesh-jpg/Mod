package com.example.craftassistant.storage;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ConsolidationPolicyTest {
    private ConsolidationPolicy.Stack stack(String key,int n,boolean movable){return new ConsolidationPolicy.Stack(key,n,64,movable);}
    @Test void consolidatesTowardMainChest(){
        var main=new ConsolidationPolicy.Container("main",0,List.of(stack("cobble",32,true),stack("",0,false)));
        var secondary=new ConsolidationPolicy.Container("secondary",1,List.of(stack("cobble",64,true),stack("protected",1,false)));
        var move=ConsolidationPolicy.choose(List.of(secondary,main),m->true).orElseThrow();
        assertEquals("main",move.target());assertEquals("secondary",move.source());assertEquals("cobble",move.key());
    }
    @Test void fullDestinationAndRejectedPairNeverMoves(){
        var full=new ConsolidationPolicy.Container("full",0,List.of(stack("other",64,true)));
        var source=new ConsolidationPolicy.Container("source",1,List.of(stack("cobble",64,true)));
        assertTrue(ConsolidationPolicy.choose(List.of(full,source),m->true).isEmpty());
        var empty=new ConsolidationPolicy.Container("empty",0,List.of(stack("",0,false)));
        assertTrue(ConsolidationPolicy.choose(List.of(empty,source),m->false).isEmpty());
    }
    @Test void neverMovesFromHigherPriorityOrProtected(){
        var main=new ConsolidationPolicy.Container("main",0,List.of(stack("cobble",64,true)));
        var secondary=new ConsolidationPolicy.Container("secondary",1,List.of(stack("protected",1,false),stack("",0,false)));
        assertTrue(ConsolidationPolicy.choose(List.of(main,secondary),m->true).isEmpty());
    }
    @Test void partialDestinationWinsEvenWithLargerUnrelatedStack(){
        var target=new ConsolidationPolicy.Container("a",0,List.of(stack("x",50,false),stack("",0,false)));
        var source=new ConsolidationPolicy.Container("b",1,List.of(stack("y",64,true),stack("x",14,true)));
        assertEquals("x",ConsolidationPolicy.choose(List.of(target,source),m->true).orElseThrow().key());
        assertEquals("y",ConsolidationPolicy.choose(List.of(target,source),m->!m.key().equals("x")).orElseThrow().key());
    }
}
