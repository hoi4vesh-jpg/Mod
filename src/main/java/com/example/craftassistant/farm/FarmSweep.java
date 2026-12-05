package com.example.craftassistant.farm;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import java.util.*;

/** Visit nearby 6x4x6 tiles first. Only the frontier and one tile's tasks are retained. */
final class FarmSweep {
    private final FarmConfig.Zone zone;
    private final Set<BlockPos> discovered = new HashSet<>();
    private final List<BlockPos> frontier = new ArrayList<>();
    private final List<BlockPos> cells = new ArrayList<>(144);

    FarmSweep(FarmConfig.Zone zone, BlockPos player) {
        this.zone = zone;
        add(new BlockPos(tile(player.getX(),zone.minX(),zone.maxX(),6),
                tile(player.getY(),zone.minY(),zone.maxY(),4), tile(player.getZ(),zone.minZ(),zone.maxZ(),6)));
    }

    private static int tile(int p, int min, int max, int width) {
        return (Math.max(min, Math.min(max,p)) - min) / width;
    }

    private BlockPos corner(BlockPos tile) {
        return new BlockPos(zone.minX()+tile.getX()*6,zone.minY()+tile.getY()*4,zone.minZ()+tile.getZ()*6);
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
            for (int z=from.getZ();z<=Math.min(zone.maxZ(),from.getZ()+5);z++)
                for (int x=from.getX();x<=Math.min(zone.maxX(),from.getX()+5);x++) cells.add(new BlockPos(x,y,z));
        return true;
    }

    private double distance(BlockPos t,BlockPos p) {return corner(t).add(2,1,2).getSquaredDistance(p);}
    List<BlockPos> cells() {return cells;}
}
