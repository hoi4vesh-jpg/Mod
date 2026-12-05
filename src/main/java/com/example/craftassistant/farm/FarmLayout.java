package com.example.craftassistant.farm;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

final class FarmLayout {
    enum Cell { BED, WATER, CHANNEL, LIGHT, AISLE, FRUIT, POST }
    record Plan(FarmConfig.Zone zone,int beds,int water,int lights) {}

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
        int x=p.getX()-z.minX(), row=p.getZ()-z.minZ();
        if(!z.adaptive())return cell(z.crop(),x,row);
        if(z.crop()==FarmRules.Crop.WART&&z.layout()<=2)return Cell.BED;
        return z.layout()%2==1 ? adaptiveCell(z.crop(),x,row,width(z),length(z))
                : adaptiveCell(z.crop(),row,x,length(z),width(z));
    }

    static int width(FarmConfig.Zone z){return z.maxX()-z.minX()+1;}
    static int length(FarmConfig.Zone z){return z.maxZ()-z.minZ()+1;}

    private static boolean wellAt(int n,int span,int pitch,boolean paired){
        int start=n/pitch*pitch;
        int center=Math.min(pitch,span-start)/2;
        return n==start+(paired?center-center%2:center);
    }

    private static boolean lampAt(int n,int span){
        return n%4==1||n==span-1&&n%4==0;
    }

    private static boolean fieldWater(int cross,int along,int width,int length){
        return wellAt(cross,width,9,false)&&wellAt(along,length,9,false);
    }

    private static boolean fieldLight(int cross,int along,int width,int length){
        if(lampAt(cross,width)&&lampAt(along,length))return true;
        // Move a light pad one block when its regular location is an irrigation well.
        if(lampAt(cross,width)){
            if(along>0&&lampAt(along-1,length)&&fieldWater(cross,along-1,width,length))return true;
            if(along==length-2&&lampAt(along+1,length)&&fieldWater(cross,along+1,width,length))return true;
        }
        return length==1&&width>1&&lampAt(cross==0?1:cross-1,width)
                &&fieldWater(cross==0?1:cross-1,along,width,length);
    }

    private static Cell adaptiveCell(FarmRules.Crop crop,int cross,int along,int width,int length){
        if(cross<0||along<0||cross>=width||along>=length)return Cell.AISLE;
        switch(crop){
            case BERRY:
                if(along==0)return Cell.AISLE;
                if(cross%2==0)return lampAt(along,length)?Cell.LIGHT:Cell.AISLE;
                return along==1?Cell.POST:Cell.BED;
            case BAMBOO:
                return cross%2==1?Cell.BED:lampAt(along,length)?Cell.LIGHT:Cell.AISLE;
            case CANE:
                if(along==0||along==length-1)return Cell.AISLE;
                if(cross%4==2&&cross+1<width)return wellAt(along-1,length-2,15,false)?Cell.WATER:Cell.CHANNEL;
                if(cross%4==1&&cross+2<width||cross%4==3)return Cell.BED;
                return Cell.AISLE;
            case CACTUS:
                return cross%2==1&&along%2==1&&cross+1<width&&along+1<length?Cell.BED:Cell.AISLE;
            case COCOA:
                return cross%2==1&&along%2==1?Cell.BED:Cell.AISLE;
            case WART:
                if(cross%3!=0&&width>1)return Cell.BED;
                if((along%6==2||along==length-1&&along%6==0)&&(width>1||length>1))return Cell.LIGHT;
                return width==1?Cell.BED:Cell.AISLE;
            case PUMPKIN, MELON:
                if(cross%2==1)return Cell.FRUIT;
                if(cross+1>=width)return Cell.AISLE;
                if(wellAt(cross,width,8,true)&&wellAt(along,length,9,false))return Cell.WATER;
                return cross%4==0&&lampAt(along,length)?Cell.LIGHT:Cell.BED;
            default:
                if(fieldWater(cross,along,width,length))return Cell.WATER;
                if(fieldLight(cross,along,width,length))return Cell.LIGHT;
                return Cell.BED;
        }
    }

    static Direction rowDirection(FarmConfig.Zone z){return z.layout()%2==1?Direction.SOUTH:Direction.EAST;}
    static Direction aisleDirection(FarmConfig.Zone z){return z.layout()%2==1?Direction.WEST:Direction.NORTH;}

    static Plan plan(FarmConfig.Zone selection) {
        Plan first=plan(selection,1), second=plan(selection,2);
        if(first.beds()!=second.beds())return first.beds()>second.beds()?first:second;
        if(first.water()!=second.water())return first.water()<second.water()?first:second;
        return length(selection)>=width(selection)?first:second;
    }

    private static Plan plan(FarmConfig.Zone s,int direction) {
        int top=s.minY()+(s.crop()==FarmRules.Crop.COCOA?1:0);
        var zone=new FarmConfig.Zone(s.scope(),s.minX(),s.minY(),s.minZ(),s.maxX(),top,s.maxZ(),s.crop(),true,s.crop()==FarmRules.Crop.WART?direction+2:direction);
        int beds=0,water=0,lights=0;
        int width=direction==1?width(zone):length(zone);
        int length=direction==1?length(zone):width(zone);
        for(int cross=0;cross<width;cross++)for(int along=0;along<length;along++)
            switch(adaptiveCell(zone.crop(),cross,along,width,length)){
            case BED -> beds++;
            case WATER -> water++;
            case LIGHT -> lights++;
            default -> {}
        }
        return new Plan(zone,beds,water,lights);
    }

    static boolean improves(Plan original,Plan candidate){
        return candidate.beds()>original.beds()
                && candidate.beds()*original.zone().floorSize()>original.beds()*candidate.zone().floorSize();
    }

    static boolean fits(FarmConfig.Zone z) {
        return (z.adaptive()?z.size()>0&&z.size()<=262144:width(z)==9&&length(z)==9)
                && z.maxY()-z.minY()==(z.crop()==FarmRules.Crop.COCOA?1:0);
    }
    private FarmLayout() {}
}
