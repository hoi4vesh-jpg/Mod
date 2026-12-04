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
    public StorageScreen(){super(Text.literal("Storage Assistant"));}
    @Override protected void init(){
        if(client.crosshairTarget instanceof BlockHitResult hit)aimed=hit.getBlockPos().toImmutable();
        int w=Math.min(300,width-12),x=(width-w)/2,half=(w-4)/2,y=35;
        if(dropdown){
            int cols=2,per=Math.max(2,((height-65)/24)*cols),start=pickerPage*per;
            var cats=StorageRules.Category.values();
            for(int i=start;i<Math.min(start+per,cats.length);i++){
                final var cat=cats[i];int n=i-start;
                addDrawableChild(ButtonWidget.builder(Text.literal(cat.label).styled(s->s.withColor(cat.color())),b->{category=cat;dropdown=false;clearChildren();init();})
                    .dimensions(x+(n%cols)*(half+4),y+(n/cols)*24,half,20).build());
            }
            addDrawableChild(ButtonWidget.builder(Text.literal("<"),b->{pickerPage=Math.max(0,pickerPage-1);clearChildren();init();}).dimensions(x,height-24,28,20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal(">"),b->{if((pickerPage+1)*per<cats.length)pickerPage++;clearChildren();init();}).dimensions(x+32,height-24,28,20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("Назад"),b->{dropdown=false;clearChildren();init();}).dimensions(x+w-70,height-24,70,20).build());
            return;
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("▼ "+category.label).styled(s->s.withColor(category.color())),b->{dropdown=true;pickerPage=0;clearChildren();init();})
            .dimensions(x,y,w,20).build());
        var cfg=CraftAssistantClient.SORTER.config();
        addDrawableChild(ButtonWidget.builder(Text.literal("Выход: ПКМ"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.OUTPUT))
            .dimensions(x,y+24,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Вход: ПКМ"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.DIRTY))
            .dimensions(x+half+4,y+24,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Зона: два угла"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.ZONE))
            .dimensions(x,y+48,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Удалить: ПКМ"),b->edit(com.example.craftassistant.storage.StorageEdit.Mode.REMOVE))
            .dimensions(x+half+4,y+48,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Проверка: "+(cfg.audit()?"вкл":"выкл")),b->{cfg.toggleAudit();b.setMessage(Text.literal("Проверка: "+(cfg.audit()?"вкл":"выкл")));})
            .dimensions(x,y+72,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Резерв: "+(cfg.fallback()?"вкл":"выкл")),b->{
            if(cfg.fallback()){cfg.toggleFallback();b.setMessage(Text.literal("Резерв: выкл"));return;}
            client.setScreen(new net.minecraft.client.gui.screen.ConfirmScreen(ok->{
                if(ok)cfg.toggleFallback();client.setScreen(new StorageScreen());
            },Text.literal("Разрешить неотмеченные сундуки?"),Text.literal("Только рядом, когда нет категории. Включай в своём складе.")));
        }).dimensions(x+half+4,y+72,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Сжатие: "+(cfg.compress()?"вкл":"выкл")),b->{cfg.toggleCompress();b.setMessage(Text.literal("Сжатие: "+(cfg.compress()?"вкл":"выкл")));})
            .dimensions(x,y+96,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Ходьба: "+(cfg.walk()?"вкл":"выкл")),b->{cfg.toggleWalk();b.setMessage(Text.literal("Ходьба: "+(cfg.walk()?"вкл":"выкл")));})
            .dimensions(x+half+4,y+96,half,20).build());
        int third=(w-8)/3;
        addDrawableChild(ButtonWidget.builder(Text.literal("Инвентарь"),b->start(StorageAssistant.Source.INVENTORY)).dimensions(x,y+120,third,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Кирка"),b->start(StorageAssistant.Source.PICKAXE)).dimensions(x+third+4,y+120,third,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Грязные"),b->start(StorageAssistant.Source.DIRTY)).dimensions(x+2*(third+4),third+y+120-third,third,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Стоп"),b->{CraftAssistantClient.SORTER.stop(client);com.example.craftassistant.storage.StorageEdit.stop();message="Остановлено.";}).dimensions(x,y+144,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Назад"),b->client.setScreen(new CraftAssistantScreen())).dimensions(x+half+4,y+144,half,20).build());
    }
    private void edit(com.example.craftassistant.storage.StorageEdit.Mode mode){
        if(CraftAssistantClient.SORTER.active()||CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive()){message="Сначала останови автоматизацию.";return;}
        com.example.craftassistant.storage.StorageEdit.start(client,mode,category);
    }
    private void start(StorageAssistant.Source source){
        if(CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive()){message="Останови автокрафт перед сортировкой.";return;}
        com.example.craftassistant.storage.StorageEdit.stop();
        CraftAssistantClient.SORTER.start(client,source);
    }
    @Override public void render(DrawContext ctx,int mouseX,int mouseY,float delta){
        renderBackground(ctx);
        int w=Math.min(316,width-4);ctx.fill((width-w)/2,3,(width+w)/2,height-3,0xE9202632);
        super.render(ctx,mouseX,mouseY,delta);
        ctx.drawCenteredTextWithShadow(textRenderer,title,width/2,8,0xFFFFFF);
        var cfg=CraftAssistantClient.SORTER.config();String scope=StorageConfig.scope(client);
        ctx.drawCenteredTextWithShadow(textRenderer,Text.literal("Сундуки: "+cfg.points(scope).size()+" | Зоны: "+cfg.zones(scope).size()),width/2,22,0xBBBBBB);
        if(!dropdown&&height>225)ctx.drawCenteredTextWithShadow(textRenderer,Text.literal(message.isEmpty()?CraftAssistantClient.SORTER.status():message),width/2,205,0xFFFFAA);
    }
    @Override public boolean shouldPause(){return false;}
}
