package com.example.craftassistant.storage;
import java.util.List;
public final class CapacityPolicy {
    private CapacityPolicy(){}
    public record Cell(boolean accepts,boolean empty,boolean matches,int count,int limit){}
    public static long capacity(List<Cell> cells){
        long total=0;
        for(var cell:cells)if(cell.accepts()&&(cell.empty()||cell.matches()))
            total+=Math.max(0,cell.limit()-cell.count());
        return total;
    }
}
