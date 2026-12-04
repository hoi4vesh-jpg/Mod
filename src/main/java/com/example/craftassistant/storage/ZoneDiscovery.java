package com.example.craftassistant.storage;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import java.util.*;

/** Enumerates only loaded chunks and their block entities, independent of cuboid volume. */
public final class ZoneDiscovery {
    private ZoneDiscovery(){}
    public record Result(Set<BlockPos> containers,long missingChunks){}
    public static Result find(MinecraftClient c,List<StorageConfig.Zone> zones){
        Set<BlockPos> containers=new HashSet<>();
        if(c.world==null||c.player==null)return new Result(containers,0);
        int radius=Math.max(2,c.options.getViewDistance().getValue()+2);
        int px=c.player.getBlockX()>>4,pz=c.player.getBlockZ()>>4;
        long missing=0;
        for(var z:zones){
            int minX=z.minX()>>4,maxX=z.maxX()>>4,minZ=z.minZ()>>4,maxZ=z.maxZ()>>4;
            long total=(maxX-(long)minX+1)*(maxZ-(long)minZ+1);
            long loaded=0;
            for(int x=Math.max(minX,px-radius);x<=Math.min(maxX,px+radius);x++)
                for(int zz=Math.max(minZ,pz-radius);zz<=Math.min(maxZ,pz+radius);zz++){
                    if(!c.world.isChunkLoaded(new BlockPos(x*16,c.player.getBlockY(),zz*16)))continue;
                    loaded++;
                    for(BlockPos pos:c.world.getChunk(x,zz).getBlockEntities().keySet())
                        if(z.contains(pos)&&StorageAssistant.container(c,pos))containers.add(pos.toImmutable());
                }
            missing+=Math.max(0,total-loaded);
        }
        return new Result(Set.copyOf(containers),missing);
    }
}
