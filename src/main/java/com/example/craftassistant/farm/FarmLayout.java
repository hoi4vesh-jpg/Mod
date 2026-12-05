package com.example.craftassistant.farm;

import net.minecraft.util.math.BlockPos;
import java.util.ArrayList;
import java.util.List;

final class FarmLayout {
    enum Cell { BED, WATER, LIGHT, AISLE }

    static Cell cell(int x,int z) {return cell(FarmRules.Crop.CARROT,x,z);}

    private static boolean well(int x,int z) {
        return (x==2 || x==6) && (z==2 || z==6);
    }

    static boolean touchesWater(int x,int z) {
        return well(x+1,z)||well(x-1,z)||well(x,z+1)||well(x,z-1);
    }

    static Cell cell(FarmRules.Crop crop,int x,int z) {
        if(x<0||x>8||z<0||z>8) return Cell.AISLE;
        if(crop==FarmRules.Crop.CANE) {
            if(well(x,z))return Cell.WATER;
            if((x==1||x==7)&&(z==1||z==7))return Cell.LIGHT;
            return touchesWater(x,z)?Cell.BED:Cell.AISLE;
        }
        if(crop.hoe()&&x==4&&z==4)return Cell.WATER;
        if(well(x,z))return Cell.LIGHT;
        boolean bed=switch(crop.kind) {
            case FIELD,WART -> true;
            case FRUIT -> x%2==0;
            case BERRY,COLUMN,COCOA -> x%2==1&&(crop!=FarmRules.Crop.CACTUS&&crop!=FarmRules.Crop.COCOA||z%2==1);
        };
        return bed?Cell.BED:Cell.AISLE;
    }

    static Cell cell(FarmConfig.Zone z,BlockPos p) {
        return cell(z.crop(),p.getX()-z.minX(),p.getZ()-z.minZ());
    }

    static List<FarmConfig.Zone> modules(FarmConfig.Zone selection) {
        if(selection.minY()!=selection.maxY())return List.of();
        var result=new ArrayList<FarmConfig.Zone>();
        int top=selection.minY()+(selection.crop()==FarmRules.Crop.COCOA?1:0);
        for(int z=selection.minZ();z+8<=selection.maxZ();z+=10)
            for(int x=selection.minX();x+8<=selection.maxX();x+=10)
                result.add(new FarmConfig.Zone(selection.scope(),x,selection.minY(),z,x+8,top,z+8,selection.crop(),true));
        return result;
    }

    static boolean fits(FarmConfig.Zone z) {
        return z.maxX()-z.minX()==8 && z.maxZ()-z.minZ()==8
                && z.maxY()-z.minY()==(z.crop()==FarmRules.Crop.COCOA?1:0);
    }
    private FarmLayout() {}
}
