package com.example.craftassistant.farm;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import java.util.*;

/** Visit nearby 6x4x6 tiles first. Only the frontier and one tile's tasks are retained. */
final class FarmSweep {
    private final FarmConfig.Zone zone;
    private final int spanX,spanY,spanZ;
    private final Set<BlockPos> discovered = new HashSet<>();
    private final List<BlockPos> frontier = new ArrayList<>();
    private final List<BlockPos> cells = new ArrayList<>(144);

    FarmSweep(FarmConfig.Zone zone, BlockPos player) {
        this(zone,player,zone.layout()%2==0&&zone.layout()>0);
    }

    FarmSweep(FarmConfig.Zone zone, BlockPos player, boolean alongX) {
        this.zone = zone;
        boolean rows=zone.crop()==FarmRules.Crop.BERRY;

        boolean strips=rows||zone.crop()==FarmRules.Crop.WART||zone.crop().kind==FarmRules.Kind.FIELD;
        int band=rows?1:2;
        spanY=rows?1:4;
        spanX=zone.crop().kind==FarmRules.Kind.FIELD?9:strips?(alongX?(rows?64:16):band):6;
        spanZ=zone.crop().kind==FarmRules.Kind.FIELD?9:strips?(alongX?band:(rows?64:16)):6;
        add(new BlockPos(tile(player.getX(),zone.minX(),zone.maxX(),spanX),
                tile(player.getY(),zone.minY(),zone.maxY(),spanY), tile(player.getZ(),zone.minZ(),zone.maxZ(),spanZ)));
    }

    static boolean berryRunsAlongX(FarmConfig.Zone zone, BlockPos player, java.util.function.Predicate<BlockPos> bush) {
        if(zone.layout()>0)return FarmLayout.rowDirection(zone).getAxis()==Direction.Axis.X;
        int x=Math.max(zone.minX(),Math.min(player.getX(),zone.maxX()));
        int z=Math.max(zone.minZ(),Math.min(player.getZ(),zone.maxZ()));
        int xRuns=0,zRuns=0;
        for(int bx=Math.max(zone.minX(),x-12);bx<=Math.min(zone.maxX(),x+12);bx++)
            for(int bz=Math.max(zone.minZ(),z-12);bz<=Math.min(zone.maxZ(),z+12);bz++){
                var pos=new BlockPos(bx,zone.minY()+1,bz);
                if(!bush.test(pos))continue;
                if(bx<zone.maxX()&&bush.test(pos.east()))xRuns++;
                if(bz<zone.maxZ()&&bush.test(pos.south()))zRuns++;
            }
        return xRuns==zRuns?zone.maxX()-zone.minX()>zone.maxZ()-zone.minZ():xRuns>zRuns;
    }

    static int berryAxis(BlockPos pos, boolean alongX){return alongX?pos.getX():pos.getZ();}

    static int berryDirection(List<BlockPos> bushes, BlockPos player, boolean alongX) {
        var axis=bushes.stream().mapToInt(p->berryAxis(p,alongX)).summaryStatistics();
        return 2L*berryAxis(player,alongX)<=axis.getMin()+(long)axis.getMax()?1:-1;
    }

    private static int tile(int p, int min, int max, int width) {
        return (Math.max(min, Math.min(max,p)) - min) / width;
    }

    private BlockPos corner(BlockPos tile) {
        return new BlockPos(zone.minX()+tile.getX()*spanX,zone.minY()+tile.getY()*spanY,zone.minZ()+tile.getZ()*spanZ);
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
        for (int y=from.getY();y<=Math.min(zone.maxY(),from.getY()+spanY-1);y++)
            for (int z=from.getZ();z<=Math.min(zone.maxZ(),from.getZ()+spanZ-1);z++)
                for (int x=from.getX();x<=Math.min(zone.maxX(),from.getX()+spanX-1);x++) cells.add(new BlockPos(x,y,z));
        return true;
    }

    private double distance(BlockPos t,BlockPos p) {return new BlockPos(Math.max(corner(t).getX(),Math.min(p.getX(),corner(t).getX()+spanX-1)),
            corner(t).getY()+1,Math.max(corner(t).getZ(),Math.min(p.getZ(),corner(t).getZ()+spanZ-1))).getSquaredDistance(p);}
    List<BlockPos> cells() {return cells;}
}
