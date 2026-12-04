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
    public StorageScreen(){super(Text.literal("Storage Assistant"));}
    @Override protected void init(){
        if(client.crosshairTarget instanceof BlockHitResult hit)aimed=hit.getBlockPos().toImmutable();
        int w=Math.min(300,width-12),x=(width-w)/2,half=(w-4)/2,y=35;
        addDrawableChild(ButtonWidget.builder(Text.literal("Категория: "+category.label),b->{category=category.next();b.setMessage(Text.literal("Категория: "+category.label));})
            .dimensions(x,y,w,20).build());
        var cfg=CraftAssistantClient.SORTER.config();
        addDrawableChild(ButtonWidget.builder(Text.literal("Назначить выход"),b->{
            if(!StorageAssistant.container(client,aimed)){message="Наведи прицел на сундук и открой F7.";return;}
            cfg.bind(StorageConfig.scope(client),aimed,category,false);message="Выход: "+aimed+" — "+category.label;
        }).dimensions(x,y+24,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Назначить грязный"),b->{
            if(!StorageAssistant.container(client,aimed)){message="Наведи прицел на сундук и открой F7.";return;}
            cfg.bind(StorageConfig.scope(client),aimed,null,true);message="Вход: "+aimed;
        }).dimensions(x+half+4,y+24,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Угол зоны 1"),b->{
            first=aimed;firstScope=StorageConfig.scope(client);message="Первый угол: "+first;
        }).dimensions(x,y+48,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Угол зоны 2"),b->{
            if(first==null||aimed==null||!firstScope.equals(StorageConfig.scope(client))){message="Сначала запомни угол 1.";return;}
            message=cfg.addZone(firstScope,first,aimed,category)?"Зона назначена: "+category.label:"Зона слишком велика (32×16×32).";
        }).dimensions(x+half+4,y+48,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Снять привязку"),b->{if(aimed!=null)cfg.remove(StorageConfig.scope(client),aimed);message="Привязка снята.";})
            .dimensions(x,y+72,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Очистить зоны"),b->{
            client.setScreen(new net.minecraft.client.gui.screen.ConfirmScreen(ok->{
                if(ok)cfg.clearZones(StorageConfig.scope(client));client.setScreen(new StorageScreen());
            },Text.literal("Удалить все зоны этого мира?"),Text.literal("Отдельные сундуки останутся.")));
        }).dimensions(x+half+4,y+72,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Сжатие: "+(cfg.compress()?"вкл":"выкл")),b->{cfg.toggleCompress();b.setMessage(Text.literal("Сжатие: "+(cfg.compress()?"вкл":"выкл")));})
            .dimensions(x,y+96,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Ходьба: "+(cfg.walk()?"вкл":"выкл")),b->{cfg.toggleWalk();b.setMessage(Text.literal("Ходьба: "+(cfg.walk()?"вкл":"выкл")));})
            .dimensions(x+half+4,y+96,half,20).build());
        int third=(w-8)/3;
        addDrawableChild(ButtonWidget.builder(Text.literal("Инвентарь"),b->start(StorageAssistant.Source.INVENTORY)).dimensions(x,y+120,third,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Кирка"),b->start(StorageAssistant.Source.PICKAXE)).dimensions(x+third+4,y+120,third,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Грязные"),b->start(StorageAssistant.Source.DIRTY)).dimensions(x+2*(third+4),third+y+120-third,third,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Стоп"),b->{CraftAssistantClient.SORTER.stop(client);message="Остановлено.";}).dimensions(x,y+144,half,20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Назад"),b->client.setScreen(new CraftAssistantScreen())).dimensions(x+half+4,y+144,half,20).build());
    }
    private void start(StorageAssistant.Source source){
        if(CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive()){message="Останови автокрафт перед сортировкой.";return;}
        CraftAssistantClient.SORTER.start(client,source);
    }
    @Override public void render(DrawContext ctx,int mouseX,int mouseY,float delta){
        renderBackground(ctx);super.render(ctx,mouseX,mouseY,delta);
        ctx.drawCenteredTextWithShadow(textRenderer,title,width/2,8,0xFFFFFF);
        var cfg=CraftAssistantClient.SORTER.config();String scope=StorageConfig.scope(client);
        ctx.drawCenteredTextWithShadow(textRenderer,Text.literal("Сундуки: "+cfg.points(scope).size()+" | Зоны: "+cfg.zones(scope).size()),width/2,22,0xBBBBBB);
        if(height>225)ctx.drawCenteredTextWithShadow(textRenderer,Text.literal(message.isEmpty()?CraftAssistantClient.SORTER.status():message),width/2,205,0xFFFFAA);
    }
    @Override public boolean shouldPause(){return false;}
}
