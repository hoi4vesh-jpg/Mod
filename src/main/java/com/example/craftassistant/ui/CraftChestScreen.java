package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.automation.CraftAutomation;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.ResourceSource;
import com.example.craftassistant.storage.StorageConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

final class CraftChestScreen extends Screen {
    private final RecipeDefinition recipe;
    private final Runnable back;
    private int page;
    private String note;
    CraftChestScreen(RecipeDefinition recipe,Runnable back){
        super(Text.literal("Сундуки для крафта"));
        this.recipe=recipe;
        this.back=back;
    }
    @Override protected void init(){
        int w=Math.min(360,width-24), x=(width-w)/2;
        var store=CraftAssistantClient.STORE;
        String scope=StorageConfig.scope(client);
        var pins=store.craftChests(scope,recipe);
        var choices=new java.util.ArrayList<>(pins);
        for(var pos:CraftAutomation.supplyChoices(client,5))
            if(pins.stream().noneMatch(p->CraftChestPicker.sameSupply(client,pos,p)))choices.add(pos);
        addDrawableChild(WarehouseButton.builder(Text.literal("Выбрать в мире   •   ПКМ +   ЛКМ −"),
                b->CraftChestPicker.begin(client,recipe,()->client.setScreen(this))).dimensions(x,54,w,20).build());
        int rows=Math.max(1,(height-131)/23);
        int last=Math.max(0,(choices.size()-1)/rows);
        page=Math.min(last,page);
        note=choices.isEmpty()?"Нет контейнеров в радиусе 5 блоков":
                (page+1)+" / "+(last+1)+"   •   Нажми для добавления или удаления";
        for(int i=0;i<rows && page*rows+i<choices.size();i++){
            BlockPos pos=choices.get(page*rows+i);
            boolean selected=pins.contains(pos);
            double distance=Math.sqrt(client.player.squaredDistanceTo(Vec3d.ofCenter(pos)));
            String name=CraftAutomation.validSupply(client,pos)?
                    client.world.getBlockState(pos).getBlock().getName().getString():"Недоступен";
            String label=(selected?"[+]  ":"[ ]  ")+pos.toShortString()+"   •   "+name+"   "+Math.round(distance*10)/10.0+" м";
            addDrawableChild(WarehouseButton.builder(Text.literal(label),b->{
                if(!scope.equals(StorageConfig.scope(client)))return;
                if(selected)store.removeCraftChest(scope,recipe,pos);
                else if(CraftAutomation.validSupply(client,pos))store.bindCraftChest(scope,recipe,pos);
                clearChildren();init();
            }).dimensions(x,78+i*23,w,20).build());
        }
        int y=height-51;
        addDrawableChild(WarehouseButton.builder(Text.literal("‹"),b->{page--;clearChildren();init();})
                .dimensions(x,y,34,20).build()).active=page>0;
        addDrawableChild(WarehouseButton.builder(Text.literal("›"),b->{page++;clearChildren();init();})
                .dimensions(x+w-34,y,34,20).build()).active=page<last;
        addDrawableChild(WarehouseButton.builder(Text.literal("Снять все"),b->{
            store.bindCraftChest(scope,recipe,null);clearChildren();init();
        }).dimensions(x+38,y,w-76,20).build()).active=!pins.isEmpty();
        addDrawableChild(WarehouseButton.builder(Text.literal("Готово"),b->close()).dimensions(x,y+24,w,20).build());
    }
    @Override public void close(){back.run();}
    @Override public void render(DrawContext ctx,int mouseX,int mouseY,float delta){
        renderBackground(ctx);
        int half=Math.min(186,width/2-5);
        ctx.fill(width/2-half,3,width/2+half,height-3,WarehouseButton.PANEL);
        ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth("Сундуки • "+recipe.label(),width-18),width/2,9,0xFF91E5C8);
        var pins=CraftAssistantClient.STORE.craftChests(StorageConfig.scope(client),recipe);
        String detail=pins.isEmpty()?"Автопоиск":"Выбрано "+pins.size()+" • только эти сундуки";
        if(CraftAssistantClient.STORE.getResourceSource()==ResourceSource.PICKAXE)detail="Только кирка • выбор сохранён, но не используется";
        ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(detail,width-18),width/2,24,0xFFFFCF84);
        ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(note,width-18),width/2,40,0xFFB7C7D8);
        super.render(ctx,mouseX,mouseY,delta);
    }
    @Override public boolean shouldPause(){return false;}
}
