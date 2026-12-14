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
        super(Text.literal("Сундук для крафта"));
        this.recipe=recipe;
        this.back=back;
    }
    @Override protected void init(){
        int w=Math.min(360,width-24), x=(width-w)/2;
        var store=CraftAssistantClient.STORE;
        String scope=StorageConfig.scope(client);
        var pin=store.craftChest(scope,recipe);
        var choices=CraftAutomation.supplyChoices(client,5);
        addDrawableChild(ButtonWidget.builder(Text.literal("Выбрать в мире • ПКМ / ЛКМ"),
                b->CraftChestPicker.begin(client,recipe,back)).dimensions(x,54,w,20).build());
        int rows=Math.max(1,(height-131)/23);
        int last=Math.max(0,(choices.size()-1)/rows);
        page=Math.min(last,page);
        note=choices.isEmpty()?"Нет доступных контейнеров в радиусе 5 блоков":
                "Страница "+(page+1)+" / "+(last+1)+"    •    Выбери один контейнер";
        for(int i=0;i<rows && page*rows+i<choices.size();i++){
            BlockPos pos=choices.get(page*rows+i);
            double distance=Math.sqrt(client.player.squaredDistanceTo(Vec3d.ofCenter(pos)));
            String label=(pos.equals(pin)?"✓ ":"")+client.world.getBlockState(pos).getBlock().getName().getString()
                    +"   "+pos.toShortString()+"   •   "+Math.round(distance*10)/10.0+" м";
            addDrawableChild(ButtonWidget.builder(Text.literal(label),b->{
                if(!scope.equals(StorageConfig.scope(client))||!CraftAutomation.validSupply(client,pos)){
                    clearChildren();init();return;
                }
                store.bindCraftChest(scope,recipe,pos);
                close();
            }).dimensions(x,78+i*23,w,20).build());
        }
        int y=height-51;
        addDrawableChild(ButtonWidget.builder(Text.literal("‹"),b->{page--;clearChildren();init();})
                .dimensions(x,y,34,20).build()).active=page>0;
        addDrawableChild(ButtonWidget.builder(Text.literal("›"),b->{page++;clearChildren();init();})
                .dimensions(x+w-34,y,34,20).build()).active=page<last;
        addDrawableChild(ButtonWidget.builder(Text.literal("Снять привязку"),b->{
            store.bindCraftChest(scope,recipe,null);close();
        }).dimensions(x+38,y,w-76,20).build()).active=pin!=null;
        addDrawableChild(ButtonWidget.builder(Text.literal("Назад"),b->close()).dimensions(x,y+24,w,20).build());
    }
    @Override public void close(){back.run();}
    @Override public void render(DrawContext ctx,int mouseX,int mouseY,float delta){
        renderBackground(ctx);
        ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth("Сундук • "+recipe.label(),width-18),width/2,9,0xFF91E5C8);
        var pin=CraftAssistantClient.STORE.craftChest(StorageConfig.scope(client),recipe);
        String detail=pin==null?"Автопоиск":"Привязан "+pin.toShortString();
        if(CraftAssistantClient.STORE.getResourceSource()==ResourceSource.PICKAXE)detail+=" • Включён режим «Кирка»";
        ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(detail,width-18),width/2,24,0xFFFFCF84);
        ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(note,width-18),width/2,40,0xFFB7C7D8);
        super.render(ctx,mouseX,mouseY,delta);
    }
    @Override public boolean shouldPause(){return false;}
}
