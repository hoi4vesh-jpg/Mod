package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.storage.StorageAssistant;
import com.example.craftassistant.storage.StorageConfig;
import com.example.craftassistant.storage.StorageRules;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;

public final class StorageScreen extends Screen {
    private static BlockPos first;
    private static String firstScope="";
    private static StorageRules.Category category=StorageRules.Category.PLANTS;
    private BlockPos aimed;
    private String message="";
    private boolean dropdown;
    private int pickerPage;
    private boolean settings;
    public StorageScreen(){super(Text.literal("Storage Assistant"));}
    @Override protected void init(){
        if(client.crosshairTarget instanceof BlockHitResult hit)aimed=hit.getBlockPos().toImmutable();
        int w=Math.min(346,width-12),x=(width-w)/2,half=(w-6)/2,y=40;
        int step=Math.max(13,Math.min(26,(height-48)/8)),bh=step-2;
        if(settings){
            var cfg=CraftAssistantClient.SORTER.config();
        addDrawableChild(WarehouseButton.builder(Text.literal("Проверка: "+(cfg.audit()?"вкл":"выкл")),b->{cfg.toggleAudit();b.setMessage(Text.literal("Проверка: "+(cfg.audit()?"вкл":"выкл")));})
            .dimensions(x,y+step,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Резерв: "+(cfg.fallback()?"вкл":"выкл")),b->{
            if(cfg.fallback()){cfg.toggleFallback();b.setMessage(Text.literal("Резерв: выкл"));return;}
            client.setScreen(new net.minecraft.client.gui.screen.ConfirmScreen(ok->{
                if(ok)cfg.toggleFallback();client.setScreen(new StorageScreen());
            },Text.literal("Разрешить неотмеченные сундуки?"),Text.literal("Только рядом, когда нет категории. Включай в своём складе.")));
        }).dimensions(x+half+6,y+step,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Сжатие: "+(cfg.compress()?"вкл":"выкл")),b->{cfg.toggleCompress();b.setMessage(Text.literal("Сжатие: "+(cfg.compress()?"вкл":"выкл")));})
            .dimensions(x,y+step*2,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Ходьба: "+(cfg.walk()?"вкл":"выкл")),b->{cfg.toggleWalk();b.setMessage(Text.literal("Ходьба: "+(cfg.walk()?"вкл":"выкл")));})
            .dimensions(x+half+6,y+step*2,half,bh).build());

            addDrawableChild(WarehouseButton.builder(Text.literal("Сброс памяти ("+CraftAssistantClient.SORTER.cacheSize()+")"),b->{if(CraftAssistantClient.SORTER.hasJob()){message="Сначала останови задачу.";return;}CraftAssistantClient.SORTER.resetMemory(client);clearChildren();init();}).dimensions(x,y+step*4,w,bh).build());
            addDrawableChild(WarehouseButton.builder(Text.literal("Назад"),b->{settings=false;clearChildren();init();}).dimensions(x,y+step*3,w,bh).build());
            addDrawableChild(WarehouseButton.builder(Text.literal("Не трогать · ПКМ / ЛКМ снять"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.PROTECT)).dimensions(x,y+step*5,w,bh).build());return;
        }
        if(dropdown){
            int cols=2,per=Math.max(2,((height-65)/24)*cols),start=pickerPage*per;
            var cats=StorageRules.Category.values();
            for(int i=start;i<Math.min(start+per,cats.length);i++){
                final var cat=cats[i];int n=i-start;
                addDrawableChild(WarehouseButton.builder(Text.literal(cat.label).styled(s->s.withColor(cat.color())),b->{category=cat;com.example.craftassistant.storage.StorageEdit.selectCategory(cat);dropdown=false;clearChildren();init();})
                    .dimensions(x+(n%cols)*(half+6),y+(n/cols)*24,half,bh).build());
            }
            addDrawableChild(WarehouseButton.builder(Text.literal("<"),b->{pickerPage=Math.max(0,pickerPage-1);clearChildren();init();}).dimensions(x,height-24,28,20).build());
            addDrawableChild(WarehouseButton.builder(Text.literal(">"),b->{if((pickerPage+1)*per<cats.length)pickerPage++;clearChildren();init();}).dimensions(x+32,height-24,28,20).build());
            addDrawableChild(WarehouseButton.builder(Text.literal("Назад"),b->{dropdown=false;clearChildren();init();}).dimensions(x+w-70,height-24,70,20).build());
            return;
        }
        addDrawableChild(WarehouseButton.builder(Text.literal("▼ "+category.label).styled(s->s.withColor(category.color())),b->{dropdown=true;pickerPage=0;clearChildren();init();})
            .dimensions(x,y,w,bh).build());
        var cfg=CraftAssistantClient.SORTER.config();
        addDrawableChild(WarehouseButton.builder(Text.literal("Склад · ПКМ"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.OUTPUT))
            .dimensions(x,y+step,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Грязнулька · ПКМ"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.DIRTY))
            .dimensions(x+half+6,y+step,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Зона склада"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.ZONE))
            .dimensions(x,y+step*2,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Зона грязнулек"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.DIRTY_ZONE))
            .dimensions(x+half+6,y+step*2,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Автозона"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.AUTO_ZONE)).dimensions(x,y+step*3,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Границы зон"),b->{if(!CraftAssistantClient.SORTER.hasJob())client.setScreen(new ZoneResizeScreen());else message="Сначала останови задачу.";}).dimensions(x+half+6,y+step*3,half,bh).build());
        var zone=cfg.selected(StorageConfig.scope(client),client.player.getBlockPos());
        var zones=cfg.zones(StorageConfig.scope(client));
        boolean job=CraftAssistantClient.SORTER.hasJob();
        int pad=job?0:26;
        if(!job){
            addDrawableChild(WarehouseButton.builder(Text.literal("<"),b->cycle(-1)).dimensions(x,y+step*4,24,bh).build());
            addDrawableChild(WarehouseButton.builder(Text.literal(">"),b->cycle(1)).dimensions(x+w-24,y+step*4,24,bh).build());
        }
        String launch=job?"Продолжить задачу":zone==null?"Сначала выдели автозону":"Автосортировка • №"+(zones.indexOf(zone)+1);
        addDrawableChild(WarehouseButton.builder(Text.literal(launch),b->{
            if(CraftAssistantClient.SORTER.hasJob())CraftAssistantClient.SORTER.resume(client);
            else start(StorageAssistant.Source.AUTO);
        }).dimensions(x+pad,y+step*4,w-2*pad,bh).build());
        int third=(w-8)/3;
        addDrawableChild(WarehouseButton.builder(Text.literal("Инвентарь"),b->start(StorageAssistant.Source.INVENTORY)).dimensions(x,y+step*5,third,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Кирка"),b->start(StorageAssistant.Source.PICKAXE)).dimensions(x+third+4,y+step*5,third,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Грязнульки"),b->start(StorageAssistant.Source.DIRTY)).dimensions(x+2*(third+4),y+step*5,third,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Стоп"),b->{CraftAssistantClient.SORTER.stop(client);com.example.craftassistant.storage.StorageEdit.stop();message="Остановлено.";}).dimensions(x,y+step*6,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Настройки ›"),b->{settings=true;clearChildren();init();}).dimensions(x+half+6,y+step*6,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Зоны: "+(com.example.craftassistant.storage.StorageEdit.visible()?"видны":"скрыты")),b->{com.example.craftassistant.storage.StorageEdit.toggleVisible();b.setMessage(Text.literal("Зоны: "+(com.example.craftassistant.storage.StorageEdit.visible()?"видны":"скрыты")));}).dimensions(x,y+step*7,half,bh).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Назад"),b->client.setScreen(new CraftAssistantScreen())).dimensions(x+half+6,y+step*7,half,bh).build());
    }
    private void cycle(int by){
        var cfg=CraftAssistantClient.SORTER.config();var sc=StorageConfig.scope(client);var here=client.player.getBlockPos();
        var near=cfg.zones(sc).stream().filter(z->z.automatic()&&z.distanceSquared(here)<=4096).toList();
        if(near.isEmpty()){message="Рядом нет автозон.";return;}
        cfg.select(near.get(Math.floorMod(near.indexOf(cfg.selected(sc,here))+by,near.size())));
        clearChildren();init();
    }
    private void edit(com.example.craftassistant.storage.StorageEdit.Mode mode){
        if(CraftAssistantClient.FARM.hasJob()||CraftAssistantClient.SORTER.hasJob()||CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive()){message="Сначала останови автоматизацию.";return;}
        com.example.craftassistant.storage.StorageEdit.start(client,mode,category);
    }
    private void start(StorageAssistant.Source source){
        if(CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive()){message="Останови автокрафт перед сортировкой.";return;}
        com.example.craftassistant.storage.StorageEdit.stop();
        if(source==StorageAssistant.Source.AUTO&&!com.example.craftassistant.storage.StorageEdit.visible())
            com.example.craftassistant.storage.StorageEdit.toggleVisible();
        CraftAssistantClient.SORTER.start(client,source);
    }
    @Override public void render(DrawContext ctx,int mouseX,int mouseY,float delta){
        renderBackground(ctx);
        int w=Math.min(362,width-4);ctx.fill((width-w)/2,3,(width+w)/2,height-3,WarehouseButton.PANEL);
        ctx.fill((width-w)/2,3,(width+w)/2,5,WarehouseButton.ACCENT);
        super.render(ctx,mouseX,mouseY,delta);
        if(!dropdown&&!settings&&width>=330&&height>=200){int xx=(width-Math.min(346,width-12))/2+4;int step=Math.max(13,Math.min(26,(height-48)/8));
            ctx.drawItem(new net.minecraft.item.ItemStack(net.minecraft.item.Items.CHEST),xx,40+step+Math.max(0,(step-18)/2));
            ctx.drawItem(new net.minecraft.item.ItemStack(net.minecraft.item.Items.COMPASS),xx+(CraftAssistantClient.SORTER.hasJob()?0:26),40+step*4+Math.max(0,(step-18)/2));
        }
        int panelWidth=Math.min(346,width-12),left=(width-panelWidth)/2,step=Math.max(13,Math.min(26,(height-48)/8));
        if(dropdown&&step>=17){
            var cats=StorageRules.Category.values();int per=Math.max(2,((height-65)/24)*2),half=(panelWidth-6)/2;
            for(int i=pickerPage*per;i<Math.min(cats.length,(pickerPage+1)*per);i++){
                int n=i-pickerPage*per;var cat=cats[i];int bx=left+(n%2)*(half+6),by=40+n/2*24;
                ctx.fill(bx+1,by+1,bx+4,by+step-3,0xFF000000|cat.color());
                if(half>=150)ctx.drawItem(icon(cat),bx+5,by+Math.max(0,(step-18)/2));
            }
        }else if(!settings&&height>=200){ctx.drawItem(icon(category),left+4,40+Math.max(0,(step-18)/2));}
        ctx.drawCenteredTextWithShadow(textRenderer,Text.literal("STORAGE  /  СКЛАД").styled(style->style.withBold(true)),width/2,10,0xE2F2FF);
        var cfg=CraftAssistantClient.SORTER.config();String scope=StorageConfig.scope(client);
        var zone=CraftAssistantClient.SORTER.jobZone();
        if(zone==null)zone=cfg.selected(scope,client.player.getBlockPos());
        String info=zone==null?"Зон: "+cfg.zones(scope).size():"№"+(cfg.zones(scope).indexOf(zone)+1)+"  "+zone.corners();
        ctx.drawCenteredTextWithShadow(textRenderer,Text.literal(info),width/2,24,0x9CAFC5);
        if(!dropdown&&!settings&&height>250)ctx.drawCenteredTextWithShadow(textRenderer,Text.literal(message.isEmpty()?CraftAssistantClient.SORTER.status():message),width/2,height-13,0xA7D8EC);
    }
    public static net.minecraft.item.ItemStack icon(StorageRules.Category category){
        var item=switch(category){
            case PLANTS -> net.minecraft.item.Items.OAK_SAPLING;
            case STONE -> net.minecraft.item.Items.COBBLESTONE;
            case WOOD -> net.minecraft.item.Items.OAK_LOG;
            case SMELT -> net.minecraft.item.Items.FURNACE;
            case METALS -> net.minecraft.item.Items.IRON_INGOT;
            case REDSTONE -> net.minecraft.item.Items.REDSTONE;
            case MINERALS -> net.minecraft.item.Items.LAPIS_LAZULI;
            case BUILDING -> net.minecraft.item.Items.BRICKS;
            case MOB -> net.minecraft.item.Items.BONE;
            case FOOD -> net.minecraft.item.Items.APPLE;
            case OTHER -> net.minecraft.item.Items.CHEST;
            case TOOLS -> net.minecraft.item.Items.IRON_PICKAXE;
            case WEAPONS -> net.minecraft.item.Items.IRON_SWORD;
            case ARMOR -> net.minecraft.item.Items.IRON_CHESTPLATE;
            case PRECIOUS -> net.minecraft.item.Items.DIAMOND_BLOCK;
            case ALCHEMY -> net.minecraft.item.Items.BREWING_STAND;
            case FISH -> net.minecraft.item.Items.COD;
            case EXPLOSIVES -> net.minecraft.item.Items.GUNPOWDER;
            case NETHER -> net.minecraft.item.Items.NETHERRACK;
            case GLASS -> net.minecraft.item.Items.GLASS;
            case FUEL -> net.minecraft.item.Items.COAL;
            case UTILITY -> net.minecraft.item.Items.CRAFTING_TABLE;
            case HARVEST -> net.minecraft.item.Items.WHEAT;
            case FERTILIZERS -> net.minecraft.item.Items.BONE_MEAL;
            case TROPHIES -> net.minecraft.item.Items.CREEPER_HEAD;
            case RARE -> net.minecraft.item.Items.NAME_TAG;
            case OBSIDIAN -> net.minecraft.item.Items.OBSIDIAN;
            case SERVER_NBT -> net.minecraft.item.Items.NETHER_STAR;
        };
        return new net.minecraft.item.ItemStack(item);
    }
    @Override public boolean shouldPause(){return false;}
}
