package com.example.craftassistant.farm;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import java.util.*;

/** Visit nearby 6x4x6 tiles first. Only the frontier and one tile's tasks are retained. */
final class FarmSweep {
    private final FarmConfig.Zone zone;
    private final int spanX,spanZ;
    private final Set<BlockPos> discovered = new HashSet<>();
    private final List<BlockPos> frontier = new ArrayList<>();
    private final List<BlockPos> cells = new ArrayList<>(144);

    FarmSweep(FarmConfig.Zone zone, BlockPos player) {
        this.zone = zone;
        boolean rows=zone.crop()==FarmRules.Crop.BERRY;
        boolean alongX=zone.layout()%2==0&&zone.layout()>0;
        boolean strips=rows||zone.crop()==FarmRules.Crop.WART||zone.crop().kind==FarmRules.Kind.FIELD;
        int band=rows?1:2;
        spanX=zone.crop().kind==FarmRules.Kind.FIELD?9:strips?(alongX?(rows?64:16):band):6;
        spanZ=zone.crop().kind==FarmRules.Kind.FIELD?9:strips?(alongX?band:(rows?64:16)):6;
        add(new BlockPos(tile(player.getX(),zone.minX(),zone.maxX(),spanX),
                tile(player.getY(),zone.minY(),zone.maxY(),4), tile(player.getZ(),zone.minZ(),zone.maxZ(),spanZ)));
    }

    private static int tile(int p, int min, int max, int width) {
        return (Math.max(min, Math.min(max,p)) - min) / width;
    }

    private BlockPos corner(BlockPos tile) {
        return new BlockPos(zone.minX()+tile.getX()*spanX,zone.minY()+tile.getY()*4,zone.minZ()+tile.getZ()*spanZ);
    }

    private void add(BlockPos tile) {
        if (zone.contains(corner(tile)) && discovered.add(tile)) frontier.add(tile);
    }

    boolean nextTile(BlockPos player) {
        cells.clear();
        if (frontier.isEmpty()) return false;
        int nearest = 0;
        for (int i=1;i<frontier.size();i++)
            if (distance(frontier.get(i),player)<distance(frontier.get(nearest),player)) nearest=i;
        BlockPos tile=frontier.remove(nearest), from=corner(tile);
        for (Direction side:Direction.values()) add(tile.offset(side));
        for (int y=from.getY();y<=Math.min(zone.maxY(),from.getY()+3);y++)
            for (int z=from.getZ();z<=Math.min(zone.maxZ(),from.getZ()+spanZ-1);z++)
                for (int x=from.getX();x<=Math.min(zone.maxX(),from.getX()+spanX-1);x++) cells.add(new BlockPos(x,y,z));
        return true;
    }

    private double distance(BlockPos t,BlockPos p) {return new BlockPos(Math.max(corner(t).getX(),Math.min(p.getX(),corner(t).getX()+spanX-1)),
            corner(t).getY()+1,Math.max(corner(t).getZ(),Math.min(p.getZ(),corner(t).getZ()+spanZ-1))).getSquaredDistance(p);}
    List<BlockPos> cells() {return cells;}
}
