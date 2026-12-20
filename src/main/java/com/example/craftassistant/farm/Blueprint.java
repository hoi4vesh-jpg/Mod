package com.example.craftassistant.farm;

import net.minecraft.block.*;
import net.minecraft.item.*;
import net.minecraft.util.math.*;
import java.util.*;

/** World-space bill of materials, shared by preview, construction and completion checks. */
public final class Blueprint {
 public enum Design{
  BAMBOO("Растения","Бамбук"),CANE("Растения","Сахарный тростник"),
  XP("Опыт","Спавнер • ручное добивание"),LOOT("Лут мобов","Спавнер • костёр"),
  HONEY("Пчёлы","Пчёлы • мёд"),COMB("Пчёлы","Пчёлы • соты"),
  BLAZE("Ифриты","Ифриты • компактная камера"),BLAZE_WIDE("Ифриты","Ифриты • широкая камера"),
  BREW("Зельеварение","Одна стойка • 3"),BREW_ROW("Зельеварение","Ряд • 9 зелий"),BREW_BANK("Зельеварение","Два ряда • 18 зелий"),
  AUTO_SPEED("Зельеварение","Редстоун • скорость II"),
  TURBO("Зельеварение","Скорость II • стойка ×2"),
  WALL("Стены","Отдельная стена"),
  SKY("Коробки","Воздушный сад"),LINE("Зельеварение","Автолиния • скорость II"),
  HUT("Дома","Садовый домик"),LODGE("Дома","Мастерская");
  public final String category,label;
  Design(String category,String label){this.category=category;this.label=label;}
  public boolean plants(){return this==BAMBOO||this==CANE;}
  public boolean mobs(){return this==XP||this==LOOT;}
  public boolean bees(){return this==HONEY||this==COMB;}
  public boolean blaze(){return this==BLAZE||this==BLAZE_WIDE;}
  public boolean brewing(){return this==LINE||this==BREW||this==BREW_ROW||this==BREW_BANK;}
  public boolean machine(){return this==AUTO_SPEED||this==TURBO;}
  public boolean resizable(){return this==SKY||this==WALL;}
  public int limit(){return this==WALL?15512384:this==SKY?646424:plants()?8:bees()?4:this==BLAZE_WIDE?3:mobs()?3:1;}
  public String setup(){return switch(this){
   case TURBO -> "Держи стойку ×2 в руке при старте для точного выбора";
   case AUTO_SPEED -> "38 × 27 × 9 • пополни 5 сундуков, нажми кнопку один раз";
   case WALL -> "Размер в мире • 1/2 длина • 3/4 толщина • 5/6 высота";
   case LINE -> "Вход слева, выход справа • встань между стойкой и водой";
   case SKY -> "Габариты • в режиме движения меняй размер клавишами 1–6";
   case BREW,BREW_ROW,BREW_BANK -> "На стойку • 3 воды, огненный порошок, нарост, сахар, светопыль";
   case HONEY -> "Засели ульи и заполни все 9 слотов каждого раздатчика бутылочками.";
   case COMB -> "Засели ульи и положи ножницы в раздатчики.";
   case BLAZE,BLAZE_WIDE -> "Используй спавнеры ифритов. Добивай ифритов мечом через щель.";
   default -> "";
  };}
 }
 public record Cell(BlockPos pos,Block block,Direction facing,int phase,int delay){
  public Cell(BlockPos pos,Block block,Direction facing,int phase){this(pos,block,facing,phase,1);}
  public boolean adjust(BlockState s){
   return block==Blocks.REPEATER&&s.isOf(block)&&s.get(RepeaterBlock.FACING)==facing&&s.get(RepeaterBlock.DELAY)!=delay;
  }
  public Item item(){return block==Blocks.WATER?Items.WATER_BUCKET:block.asItem();}
  public boolean matches(BlockState s){
   if(block==Blocks.WATER)return s.isOf(block)&&s.getFluidState().isStill();
   if(block==Blocks.BAMBOO&&s.isOf(Blocks.BAMBOO_SAPLING))return true;
   if((block==Blocks.SAND||block==Blocks.RED_SAND)&&s.isOf(Blocks.DIRT))return true;
   if(!s.isOf(block))return false;
   if(block instanceof FenceGateBlock)return s.get(FenceGateBlock.OPEN);
   if(block instanceof CampfireBlock)return s.get(CampfireBlock.LIT);
   if(block instanceof SlabBlock)return s.get(SlabBlock.TYPE)==net.minecraft.block.enums.SlabType.BOTTOM;
   if(block==Blocks.REPEATER)return s.get(RepeaterBlock.FACING)==facing&&s.get(RepeaterBlock.DELAY)==delay;
   if(block==Blocks.OAK_BUTTON)return s.get(ButtonBlock.FACE).asString().equals("floor");
   if(facing==null)return true;
   if(block==Blocks.COMPARATOR)return s.get(ComparatorBlock.FACING)==facing;
   if(block instanceof BeehiveBlock)return s.get(BeehiveBlock.FACING)==facing;
   return block==Blocks.HOPPER?s.get(HopperBlock.FACING)==facing:s.get(FacingBlock.FACING)==facing;
  }
 }
 public final Design design;
 public final BlockPos origin;
 public final int modules;
 // Marker is used only while generating coordinates; it never becomes a cell.
 private static final Block FRAME=Blocks.STRUCTURE_VOID;
 private Map<BuildPalette.Role,Block> palette=Map.of();
 public Map<BuildPalette.Role,Block> palette(){return palette;}
 public Block selected(BuildPalette.Role role){return palette.getOrDefault(role,role.original);}
 public boolean tracks(){return design.plants()&&(design==Design.CANE?caneSoil:selected(BuildPalette.Role.BAMBOO_SOIL))!=Blocks.MUD;}
 private final Block frame;
 public int turns;
 public boolean mirrored;
 public boolean longCane;
 private Block caneSoil=Blocks.SAND;
 public Block caneSoil(){return caneSoil;}
 public BlockPos position(int x,int y,int z){
  if(mirrored)x=-x;
  return switch(turns){case 1->origin.add(-z,y,x);case 2->origin.add(-x,y,-z);case 3->origin.add(z,y,-x);default->origin.add(x,y,z);};
 }
 private Direction direction(Direction facing){
  if(facing==null||!facing.getAxis().isHorizontal())return facing;
  if(mirrored&&facing.getAxis()==Direction.Axis.X)facing=facing.getOpposite();
  for(int n=0;n<turns;n++)facing=facing.rotateYClockwise();
  return facing;
 }
 private final Map<BlockPos,Cell> cells=new LinkedHashMap<>();
 private final Set<BlockPos> clear=new HashSet<>();
 public Collection<Cell> cells(){return Collections.unmodifiableCollection(cells.values());}
 public Set<BlockPos> clearance(){return Collections.unmodifiableSet(clear);}
 public Block material(){return frame;}
 public Cell at(BlockPos pos){return cells.get(pos);}
 private Blueprint(Design d,int n,Block material,BlockPos origin){design=d;modules=n;frame=material;this.origin=origin.toImmutable();}
 public static Blueprint create(Design design,int count,Block frame,BlockPos origin){
  return create(design,count,frame,origin,0,false,Blocks.SAND);
 }
 public static Blueprint create(Design design,int count,Block frame,BlockPos origin,int turns,boolean mirrored,Block soil){
  return create(design,count,frame,origin,turns,mirrored,soil,true);
 }
 public static Blueprint create(Design design,int count,Block frame,BlockPos origin,int turns,boolean mirrored,Block soil,boolean longCane){
  return create(design,count,frame,origin,turns,mirrored,soil,longCane,Map.of());
 }
 public static Blueprint create(Design design,int count,Block frame,BlockPos origin,int turns,boolean mirrored,Block soil,boolean longCane,Map<BuildPalette.Role,Block> choices){
  if(design==Design.WALL&&count==1)count=wallSize(16,6);
  if(design==Design.SKY&&count==1)count=size(50,50,14);
  if(count<1||count>design.limit())throw new IllegalArgumentException("Число модулей вне диапазона");
  var materials=new EnumMap<BuildPalette.Role,Block>(BuildPalette.Role.class);
  materials.put(BuildPalette.Role.FRAME,frame);
  materials.put(BuildPalette.Role.CANE_SOIL,soil);
  choices.forEach((role,b)->{if(role.accepts(b))materials.put(role,b);});
  var plan=new Blueprint(design,count,materials.get(BuildPalette.Role.FRAME),origin);
  plan.palette=Map.copyOf(materials);
  plan.turns=Math.floorMod(turns,4);plan.mirrored=mirrored;plan.caneSoil=plan.selected(BuildPalette.Role.CANE_SOIL);
  plan.longCane=longCane;
  if(design==Design.CANE&&longCane)plan.caneRow(count*4);
  else if(design.plants())for(int n=0;n<count;n++)plan.row(n*6);
  else if(design.mobs())plan.chamber();
  else if(design.bees())plan.apiary();
  else if(design.blaze())plan.blazeRoom();
  else if(design.machine())plan.machine();
  else if(design==Design.WALL)plan.wall();
  else if(design==Design.SKY)plan.garden();
  else if(design==Design.LINE){
   plan.put(0,0,0,FRAME);plan.put(0,1,0,Blocks.BREWING_STAND);
   plan.put(-1,0,0,Blocks.BARREL);plan.put(1,0,0,Blocks.BARREL);
   plan.put(0,-1,3,FRAME);
   for(var side:Direction.Type.HORIZONTAL)plan.put(side.getOffsetX(),0,3+side.getOffsetZ(),FRAME);
   plan.put(0,0,3,Blocks.WATER,null,50);
  }
  else if(design.brewing()){
   int radius=design==Design.BREW?0:1;
   for(int z=0;z<=(design==Design.BREW_BANK?3:0);z+=3)for(int x=-radius;x<=radius;x++){
    plan.put(x,0,z,FRAME);
    plan.put(x,1,z,Blocks.BREWING_STAND);
   }
   if(design==Design.BREW_BANK)plan.volume(-1,0,1,1,1,2);
  }
  else plan.house(design==Design.HUT?5:8);
  plan.clear.removeAll(plan.cells.keySet());
  return plan;
 }
 // Store dimensions in the existing persisted module field (WWDDHH).
 public static int size(int w,int d,int h){
  w=MathHelper.clamp(w,8,64);
  return w*10000+MathHelper.clamp(d,8,64)*100+MathHelper.clamp(h,5,Math.min(w-1,24));
 }
 public static int wallSize(int length,int height){
  return wallSize(length,1,height);
 }
 // The low six digits stay compatible with walls saved before alpha.107.
 public static int wallSize(int length,int thickness,int height){
  int w=MathHelper.clamp(length,1,512),h=MathHelper.clamp(height,1,384);
  int d=MathHelper.clamp(thickness,1,Math.min(16,196608/(w*h)));
  return (d-1)*1000000+w*1000+h;
 }
 private int stairStart(){return Math.max(0,(width()-5)/2);}
 // Project onto the outside edge along the transformed local depth axis.
 public BlockPos serviceFeet(BlockPos cell){
  var axis=position(0,0,1).subtract(origin);
  var diff=cell.subtract(origin);
  int localZ=diff.getX()*axis.getX()+diff.getZ()*axis.getZ();
  return cell.add(axis.multiply(depth()-localZ));
 }
 public BlockPos wallLanding(int y){
  return position(stairStart()+(y%8==4?4:0),y,depth());
 }
 // Cache the detailed part of a large preview until the observer moves to a new tile.
 private BlockPos previewTile;
 private List<Cell> visibleWall=List.of(),visibleSteps=List.of();
 public Collection<Cell> previewCells(BlockPos eye,boolean steps){
  if(design!=Design.WALL||cells.size()<4096)return steps?scaffold():cells();
  var tile=new BlockPos(eye.getX()>>4,eye.getY()>>4,eye.getZ()>>4);
  if(!tile.equals(previewTile)){
   previewTile=tile;
   var center=new BlockPos(tile.getX()*16+8,tile.getY()*16+8,tile.getZ()*16+8);
   visibleWall=cells.values().stream().filter(v->v.pos().getSquaredDistance(center)<48*48).toList();
   visibleSteps=scaffold.stream().filter(v->v.pos().getSquaredDistance(center)<48*48).toList();
  }
  return steps?visibleSteps:visibleWall;
 }
 private final List<Cell> scaffold=new ArrayList<>();
 public List<Cell> scaffold(){return Collections.unmodifiableList(scaffold);}
 private void staging(int x,int y,int z,int phase){
  scaffold.add(new Cell(position(x,y,z+depth()-1),Blocks.DIRT,null,phase));
 }
 private void wall(){
  if(wallSize(width(),depth(),height())!=modules)throw new IllegalArgumentException("Размер стены");
  for(int y=0;y<height();y++)for(int z=0;z<depth();z++)for(int x=0;x<width();x++)put(x,y,z,FRAME,null,y*10);
  // Turn on alternate lanes. Each two-block step attaches to its predecessor.
  if(height()<=4)return;
  staging(stairStart(),0,1,1);
  for(int base=0;base+4<height();base+=4){
   boolean forward=base%8==0;
   int x=stairStart()+(forward?0:4),z=forward?2:3;
   if(base==0||!forward)staging(x,base,z,base*10+2);
   for(int step=1;step<=4;step++){
    x+=forward?1:-1;
    int y=base+step;
    staging(x,y-1,z,y*10-8);
    staging(x,y,z,y*10-7);
   }
   int top=base+4;
   if(z==3)staging(x,top,2,top*10-6);
   // Continuous supply path, built outwards from the landing.
   for(int i=x;i>=0;i--)staging(i,top,1,top*10-5);
   for(int i=x+1;i<width();i++)staging(i,top,1,top*10-5);
  }
 }
 public int width(){return design==Design.WALL?modules%1000000/1000:modules/10000;}
 public int depth(){return design==Design.WALL?1+modules/1000000:modules/100%100;}
 public int height(){return design==Design.WALL?modules%1000:modules%100;}
 public String dimensions(){return width()+" × "+depth()+" × "+height();}
 private static class Machine {
  static final List<Cell> PARTS=read();
  private static List<Cell> read(){
   try(var input=new java.io.BufferedReader(new java.io.InputStreamReader(
       Objects.requireNonNull(Blueprint.class.getResourceAsStream("/speed-machine.txt")),java.nio.charset.StandardCharsets.UTF_8))){
    var parts=new ArrayList<Cell>();
    for(String line:input.lines().toList()){
     var a=line.split(" ");
     var pos=new BlockPos(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]));
     var block=net.minecraft.registry.Registries.BLOCK.get(new net.minecraft.util.Identifier("minecraft",a[3]));
     int phase=block==Blocks.WATER?90:block==Blocks.OAK_BUTTON?100:10*pos.getY()+1;
     parts.add(new Cell(pos,block,Direction.byName(a[4]),phase,Integer.parseInt(a[5])));
    }
    return List.copyOf(parts);
   }catch(java.io.IOException ex){throw new java.io.UncheckedIOException(ex);}
  }
 }
 private void machine(){
  int fast=96;
  for(var part:Machine.PARTS){
   var q=part.pos();var p=position(q.getX(),q.getY(),q.getZ());
   // Shorten only the idle return leg. Leave filling, dosing and drain pulses unchanged.
   int delay=part.delay();
   if(design==Design.TURBO&&q.getX()>=13&&delay==4&&fast>0){delay=1;fast--;}
   cells.put(p,new Cell(p,part.block(),direction(part.facing()),part.phase(),delay));
  }
 }
 public String port(Cell cell){
  if(!design.machine())return "";
  var p=cell.pos();
  if(cell.block()==Blocks.CHEST){
   if(p.equals(position(1,5,1)))return "Топливо • огненный порошок";
   if(p.equals(position(-1,7,4)))return "Бутылочки • 3–27, кратно 3";
   if(p.equals(position(-1,7,0)))return "Адский нарост";
   if(p.equals(position(0,7,-1)))return "Сахар";
   return "Светопыль";
  }
  if(cell.block()==Blocks.DROPPER){
   if(p.equals(position(-1,5,4)))return "Пустые бутылочки • кратно 3";
   if(p.equals(position(-1,5,0)))return "Адский нарост";
   if(p.equals(position(0,5,-1)))return "Сахар";
   return "Светопыль";
  }
  if(cell.block()==Blocks.BREWING_STAND)return "Топливо • огненный порошок";
  if(cell.block()==Blocks.BARREL)return "Выход • скорость II";
  if(cell.block()==Blocks.OAK_BUTTON)return "Пуск • нажать один раз";
  if(cell.block()==Blocks.DISPENSER)return "Раздатчик • оставить пустым";
  return "";
 }
 private void garden(){
  int w=width(),d=depth(),top=height()-1;
  if(size(w,d,height())!=modules)throw new IllegalArgumentException("Размер коробки");
  for(int x=0;x<w;x++)for(int z=0;z<d;z++){
   put(x,0,z,FRAME,null,1);
   put(x,top,z,Blocks.GLASS,null,500);
   if(x==0||z==0||x==w-1||z==d-1)for(int y=1;y<top;y++)
    if(!(x==1&&z==0&&y<=2))put(x,y,z,Blocks.GLASS,null,10*y);
  }
  // An external staircase and service galleries keep the supply route open.
  for(int x=0;x<=top;x++){
   put(x,0,-1,FRAME,null,1);
   for(int y=0;y<=x;y++)put(x,y,-2,FRAME,null,1+10*y);
  }
  for(int y=4;y<=top;y+=4)for(int x=-1;x<=w;x++)for(int z=-1;z<=d;z++)
   if(x==-1||z==-1||x==w||z==d)put(x,y,z,FRAME,null,10*y+2);
 }
 private void put(int x,int y,int z,Block block){put(x,y,z,block,null,10+y*10);}
 private void put(int x,int y,int z,Block block,Direction facing,int phase){
  var p=position(x,y,z);
  if(block==FRAME)block=frame;
  else if(block==Blocks.GLASS)block=selected(BuildPalette.Role.WALL);
  else if(block==Blocks.BARREL)block=selected(BuildPalette.Role.OUTPUT);
  else if(block==Blocks.OAK_FENCE_GATE)block=selected(BuildPalette.Role.GATE);
  else if(block==Blocks.STONE_SLAB)block=selected(BuildPalette.Role.SLAB);
  else if(block==Blocks.TORCH)block=selected(BuildPalette.Role.LIGHT);
  else if(block==Blocks.CAMPFIRE)block=selected(BuildPalette.Role.FIRE);
  cells.put(p,new Cell(p,block,direction(facing),phase));
 }
 private void volume(int sx,int sy,int sz,int ex,int ey,int ez){
  for(int x=sx;x<=ex;x++)for(int y=sy;y<=ey;y++)for(int z=sz;z<=ez;z++)clear.add(position(x,y,z));
 }
 private Block redstoneBacking(){
  return frame.getDefaultState().isSolidBlock(net.minecraft.world.EmptyBlockView.INSTANCE,BlockPos.ORIGIN)?FRAME:Blocks.COBBLESTONE;
 }
 List<BlockPos> cartAccess(BlockPos rail){
  var column=new ArrayList<BlockPos>();
  for(int y=1;y<=5;y++){
   var pos=rail.up(y);
   if(at(pos)!=null||clear.contains(pos))column.add(pos);
  }
  return column;
 }
 Set<BlockPos> irrigationBeside(BlockPos rail){
  var result=new LinkedHashSet<BlockPos>();
  for(var side:Direction.Type.HORIZONTAL){
   var pos=rail.up().offset(side);var cell=at(pos);
   if(cell!=null&&cell.block()==Blocks.WATER)result.add(pos);
  }
  return result;
 }
 BlockPos serviceWindow(BlockPos rail){return rail.offset(direction(Direction.NORTH));}
 private void row(int start){
  boolean track=tracks();
  int lift=track?1:0;
  volume(start,0,0,start+5,5+lift,3);
  for(int i=0;i<6;i++){
   int x=start+i;
   for(int z=0;z<4;z++)put(x,0,z,FRAME);
   if(i==0)put(x,0,1,Blocks.BARREL);
   else if(i<5)put(x,0,1,Blocks.HOPPER,Direction.WEST,11+i);
   boolean edge=i==0||i==5;
   for(int y=1;y<=4+lift;y++)put(x,y,0,Blocks.GLASS,null,70+y);
   if(track)put(x,1,0,Blocks.GLASS,null,15);
   if(edge){
    for(int y=1;y<=4+lift;y++)put(x,y,1,Blocks.GLASS,null,y==1+lift&&design==Design.CANE?20:70+y);
    for(int y=1;y<=1+lift;y++)put(x,y,2,FRAME,null,20);
    if(track)put(x,1,1,Blocks.GLASS,null,15);
    continue;
   }
   if(track)put(x,1,1,Blocks.RAIL,null,17);
   put(x,1+lift,1,design==Design.CANE?caneSoil:selected(BuildPalette.Role.BAMBOO_SOIL),null,20);
   for(int y=1;y<=1+lift;y++)put(x,y,3,FRAME,null,20);
   if(track)put(x,1,2,FRAME,null,15);
   put(x,1+lift,2,design==Design.CANE?Blocks.WATER:FRAME,null,25);
   put(x,2+lift,2,FRAME,null,30);put(x,2+lift,3,FRAME,null,30);
   put(x,3+lift,2,Blocks.PISTON,Direction.NORTH,40);put(x,3+lift,3,redstoneBacking(),null,40);
   put(x,4+lift,2,Blocks.OBSERVER,Direction.NORTH,50);put(x,4+lift,3,Blocks.REDSTONE_WIRE,null,51);
   put(x,2+lift,1,design==Design.CANE?Blocks.SUGAR_CANE:Blocks.BAMBOO,null,55);
   put(x,5+lift,1,Blocks.GLASS,null,80);
  }
 }
 private void caneRow(int plants){
  boolean track=caneSoil!=Blocks.MUD;
  int lift=track?1:0,end=track?plants*2:plants+1;
  volume(0,0,0,end,5+lift,3);
  for(int x=0;x<=end;x++){
   for(int z=0;z<4;z++)put(x,0,z,FRAME);
   if(x==0)put(x,0,1,Blocks.BARREL);
   else if(x<end)put(x,0,1,Blocks.HOPPER,Direction.WEST,11);
   boolean edge=x==0||x==end,bed=!edge&&(!track||(x&1)!=0);
   for(int y=1;y<=4+lift;y++)put(x,y,0,Blocks.GLASS,null,70+y);
   if(track){
    // Full-height walls enclose each cart on all four sides before a rail or cart is placed.
    put(x,1,0,Blocks.GLASS,null,15);
    put(x,1,2,FRAME,null,15);
    put(x,1,1,bed?Blocks.RAIL:FRAME,null,bed?17:15);
   }
   for(int y=1;y<=1+lift;y++)put(x,y,3,FRAME,null,20);
   if(edge){
    for(int y=1+lift;y<=5+lift;y++)put(x,y,1,Blocks.GLASS,null,y==1+lift?20:70+y);
    put(x,1+lift,2,FRAME,null,20);
    continue;
   }
   // Use a source at each bed so both survival air updates and server crop checks
   // see irrigation beside the soil, even before water spreads through the channel.
   if(bed)put(x,1+lift,2,Blocks.WATER,null,25);
   if(!bed){
    put(x,1+lift,1,FRAME,null,20);
    for(int y=2+lift;y<=5+lift;y++)put(x,y,1,Blocks.GLASS,null,74+y);
   }
   else{
    put(x,1+lift,1,caneSoil,null,20);
    put(x,2+lift,1,Blocks.SUGAR_CANE,null,55);
    put(x,5+lift,1,Blocks.GLASS,null,80);
    put(x,3+lift,2,Blocks.PISTON,Direction.NORTH,40);
    put(x,4+lift,2,Blocks.OBSERVER,Direction.NORTH,50);
    put(x,4+lift,3,Blocks.REDSTONE_WIRE,null,51);
   }
   put(x,2+lift,2,FRAME,null,30);
   put(x,2+lift,3,FRAME,null,30);put(x,3+lift,3,redstoneBacking(),null,40);
  }
 }
 boolean channel(BlockPos pos){
  if(!longCane||design!=Design.CANE||at(pos)!=null)return false;
  int y=caneSoil==Blocks.MUD?1:2;
  for(int x=1;x<(caneSoil==Blocks.MUD?modules*4+1:modules*8);x++)if(position(x,y,2).equals(pos))return true;
  return false;
 }
 Set<BlockPos> railSegment(BlockPos rail){
  var track=new LinkedHashSet<BlockPos>();track.add(rail);
  var forward=direction(Direction.EAST);
  for(var end:List.of(forward,forward.getOpposite())){
   for(var p=rail.offset(end);at(p)!=null&&at(p).block()==Blocks.RAIL;p=p.offset(end))track.add(p);
  }
  return track;
 }
 /** The floor and retaining walls of the connected irrigation channel. */
 Set<BlockPos> waterBoundary(BlockPos source){
  if(design!=Design.CANE)return Set.of();
  var open=new ArrayDeque<BlockPos>();
  var water=new HashSet<BlockPos>();
  var boundary=new LinkedHashSet<BlockPos>();
  open.add(source);
  while(!open.isEmpty()){
   var pos=open.remove();
   if(!water.add(pos))continue;
   boundary.add(pos.down());
   for(var side:Direction.Type.HORIZONTAL){
    var neighbor=pos.offset(side);var cell=at(neighbor);
    if(cell!=null&&cell.block()==Blocks.WATER||channel(neighbor)){
     if(!water.contains(neighbor))open.add(neighbor);
    }else boundary.add(neighbor);
   }
  }
  return boundary;
 }
 /** Include both ends and the sides of each legacy straight rail segment. */
 Set<BlockPos> railStops(BlockPos rail){
  var stops=new LinkedHashSet<BlockPos>();
  if(longCane&&design==Design.CANE){
   for(var side:Direction.Type.HORIZONTAL)stops.add(rail.offset(side));
   return stops;
  }
  var forward=direction(Direction.EAST);
  for(var end:List.of(forward,forward.getOpposite())){
   var p=rail;
   while(at(p)!=null&&at(p).block()==Blocks.RAIL){
    stops.add(p.offset(forward.rotateYClockwise()));
    stops.add(p.offset(forward.rotateYCounterclockwise()));
    p=p.offset(end);
   }
   stops.add(p);
  }
  return stops;
 }
 private void house(int width){
  volume(0,0,0,width-1,4,5);
  for(int x=0;x<width;x++)for(int z=0;z<6;z++){
   put(x,0,z,FRAME);put(x,4,z,FRAME);
   if(x!=0&&x!=width-1&&z!=0&&z!=5)continue;
   for(int y=1;y<=3;y++){
    if(x==width/2&&z==0&&y<3)continue;
    put(x,y,z,y==2&&(x==2||z==2)?Blocks.GLASS:FRAME);
   }
  }
  put(1,1,1,Blocks.TORCH);
 }
 private void apiary(){
  int end=modules*3+1;
  boolean honey=design==Design.HONEY;
  int front=honey?-9:0,roof=honey?5:4;
  volume(0,0,front,end,roof,4);
  for(int x=0;x<=end;x++)for(int z=front;z<=4;z++){
   boolean edge=x==0||x==end||z==front||z==4;
   put(x,0,z,FRAME);
   if(z<=2)put(x,roof,z,Blocks.GLASS,null,88);
   if(edge)for(int y=1;y<roof;y++)put(x,y,z,Blocks.GLASS,null,z==4&&y>=2?89:70+y);
  }
  for(int n=0;n<modules;n++){
   int x=n*3+2;
   put(x,0,4,Blocks.BARREL,null,10);
   put(x,0,3,Blocks.HOPPER,Direction.SOUTH,11);
   put(x,0,2,Blocks.HOPPER,Direction.SOUTH,12);
   put(x,1,1,Blocks.DIRT,null,20);
   put(x,2,1,Blocks.DANDELION,null,35);
   put(x,2,2,Blocks.BEEHIVE,Direction.NORTH,40);
   put(x,2,4,Blocks.COBBLESTONE,null,42);
   put(x,3,2,Blocks.DISPENSER,Direction.DOWN,50);
   put(x,3,4,Blocks.REDSTONE_WIRE,null,51);
   if(honey){
    put(x,1,3,FRAME,null,20);
    put(x,2,3,Blocks.COMPARATOR,Direction.NORTH,45);
    put(x,3,3,FRAME,null,50);
    put(x,4,2,Blocks.REDSTONE_WIRE,null,51);
    put(x,4,3,Blocks.REDSTONE_WIRE,null,51);
    // Eleven wires give a side input of five. Glass prevents the reference line
    // from locking the hopper beneath the hive.
    for(int z=-8;z<=3;z++){
     put(x+1,1,z,Blocks.TINTED_GLASS,null,20);
     put(x+1,2,z,z==-8?Blocks.REDSTONE_BLOCK:Blocks.REDSTONE_WIRE,null,52);
    }
    put(x,4,1,Blocks.GLASS,null,75);
   }else{
    put(x,2,3,Blocks.OBSERVER,Direction.NORTH,45);
    put(x,3,3,Blocks.REDSTONE_WIRE,null,51);
    put(x+1,2,2,Blocks.GLASS,null,67);
   }
   put(x-1,2,2,Blocks.GLASS,null,67);
   put(x-1,3,2,Blocks.GLASS,null,68);put(x+1,3,2,Blocks.GLASS,null,68);
   put(x,1,2,Blocks.HOPPER,Direction.DOWN,14);
  }
 }
 private void blazeRoom(){
  int far=design==Design.BLAZE?10:14;
  volume(0,0,0,far,6,10);
  for(int x=0;x<=far;x++)for(int z=0;z<=10;z++){
   boolean wall=x==0||x==far||z==0||z==10;
   put(x,0,z,FRAME);
   put(x,6,z,FRAME,null,98);
   if(wall)for(int y=1;y<=5;y++)put(x,y,z,FRAME,null,60+y);
  }
  for(int x=1;x<far;x++){
   put(x,1,10,Blocks.STONE_SLAB,null,64);
   put(x,0,10,Blocks.BARREL,null,10);
   put(x,0,9,Blocks.HOPPER,Direction.SOUTH,12);
  }
  for(int i=0;i<modules;i++){
   int x=new int[]{5,8,11}[i];
   put(x,0,4,FRAME);
   put(x,1,4,Blocks.SPAWNER,null,80);
  }
 }
 private void chamber(){
  volume(0,0,0,10,7,10);
  // Upper floor sends mobs south into the lowered east/west trench.
  for(int x=0;x<=10;x++)for(int z=0;z<=10;z++){
   boolean edge=x==0||x==10||z==0||z==10;
   if(z<=8||edge)put(x,3,z,FRAME);
   if(z==9&&x!=5)put(x,2,z,FRAME);
   if(edge)for(int y=4;y<=6;y++)put(x,y,z,FRAME,null,60+y);
   put(x,7,z,FRAME,null,100);
   if(z==1&&x>0&&x<10)put(x,4,z,Blocks.WATER,null,82);
   // Service stairs on the east wall give the builder access to the roof.
   if(x==10&&z<=6)for(int y=0;y<=z;y++)put(11,y,z,FRAME);
   if(edge)for(int y=0;y<3;y++){
    if(x==5&&z==10)continue;
    put(x,y,z,FRAME);
   }
  }
  // Support under the raised floor and a support for floating spawners.
  for(int y=0;y<3;y++)put(1,y,1,FRAME);
  for(int x=4;x<=6;x++)for(int y=0;y<3;y++){
   if(x!=5)put(x,y,9,FRAME);
   if(y<=1)put(x,y,8,FRAME);
  }
  put(5,0,10,Blocks.BARREL);put(5,0,9,Blocks.HOPPER,Direction.SOUTH,12);
  if(design==Design.LOOT)put(5,1,9,Blocks.CAMPFIRE);
  put(5,2,10,FRAME);
  // Bottom slab at the outside window leaves half a block open for the sword.
  put(5,1,10,Blocks.STONE_SLAB);
  put(5,3,9,Blocks.OAK_FENCE_GATE,null,78);
  put(1,3,9,Blocks.WATER,null,81);put(9,3,9,Blocks.WATER,null,81);
  for(int i=0;i<modules;i++){
   int x=new int[]{5,3,7}[i];
   put(x,4,4,FRAME);put(x,5,4,Blocks.SPAWNER,null,80);
  }
 }
}
