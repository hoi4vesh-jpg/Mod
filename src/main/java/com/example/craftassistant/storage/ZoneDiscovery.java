package com.example.craftassistant.storage;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import java.util.*;

/** Loaded block-entity discovery, with optional cumulative chunk coverage for auto zones. */
public final class ZoneDiscovery {
    private ZoneDiscovery(){}
    public record Result(Set<BlockPos> containers,long missingChunks,BlockPos frontier){}
    private static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    public static Result find(MinecraftClient c,List<StorageConfig.Zone> zones){return find(c,zones,new HashSet<>());}
    public static Result find(MinecraftClient c,List<StorageConfig.Zone> zones,Set<Long> visited){
        Set<BlockPos> containers=new HashSet<>();
        if(c.world==null||c.player==null)return new Result(containers,0,null);
        int radius=Math.max(2,c.options.getViewDistance().getValue()+2);
        int px=c.player.getBlockX()>>4,pz=c.player.getBlockZ()>>4;
        long missing=0;BlockPos frontier=null;long best=Long.MAX_VALUE;
        for(var z:zones){
            for(var cell:z.added()){
                var pos=cell.pos();
                if(c.world.isChunkLoaded(pos)){
                    if(StorageAssistant.container(c,pos))containers.add(pos);
                }else{missing++;if(frontier==null)frontier=pos;}
            }
            int minX=z.minX()>>4,maxX=z.maxX()>>4,minZ=z.minZ()>>4,maxZ=z.maxZ()>>4;
            long total=(maxX-(long)minX+1)*(maxZ-(long)minZ+1);
            for(int x=Math.max(minX,px-radius);x<=Math.min(maxX,px+radius);x++)
                for(int zz=Math.max(minZ,pz-radius);zz<=Math.min(maxZ,pz+radius);zz++){
                    if(!c.world.isChunkLoaded(new BlockPos(x*16,c.player.getBlockY(),zz*16)))continue;
                    visited.add(key(x,zz));
                    for(BlockPos pos:c.world.getChunk(x,zz).getBlockEntities().keySet())
                        if(z.contains(pos)&&StorageAssistant.container(c,pos))containers.add(pos.toImmutable());
                }
            long covered=visited.stream().filter(k->{int x=(int)(k>>32),zz=(int)(long)k;return x>=minX&&x<=maxX&&zz>=minZ&&zz<=maxZ;}).count();
            missing+=Math.max(0,total-covered);
            if(covered>=total)continue;
            int cx=Math.max(minX,Math.min(maxX,px)),cz=Math.max(minZ,Math.min(maxZ,pz));
            // Look for a near unexplored chunk without enumerating the entire cuboid.
            for(int x=Math.max(minX,cx-radius-5);x<=Math.min(maxX,cx+radius+5);x++)
                for(int zz=Math.max(minZ,cz-radius-5);zz<=Math.min(maxZ,cz+radius+5);zz++){
                    if(visited.contains(key(x,zz)))continue;
                    long dist=Math.abs(x-(long)px)+Math.abs(zz-(long)pz);
                    if(dist<best){best=dist;frontier=new BlockPos(x*16+8,c.player.getBlockY(),zz*16+8);}
                }
        }
        return new Result(Set.copyOf(containers),missing,frontier);
    }
}
