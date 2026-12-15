package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.automation.CraftPlanner;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import java.util.*;

public final class LocalRecipeBookScreen extends Screen {
    private final CraftingScreen table;
    private TextFieldWidget search;
    private boolean availableOnly;
    private int page, left, top, columns, rows;
    public LocalRecipeBookScreen(CraftingScreen table){super(Text.literal("Книга Craft Assistant"));this.table=table;}
    @Override protected void init(){
        int w=Math.min(260,width-16),h=Math.min(210,height-12);
        left=(width-w)/2;top=(height-h)/2;
        columns=Math.max(1,(w-20)/25);rows=Math.max(1,(h-80)/25);
        search=new TextFieldWidget(textRenderer,left+10,top+24,w-20,20,Text.literal("Поиск"));
        search.setPlaceholder(Text.literal("Поиск рецептов"));search.setChangedListener(s->page=0);addDrawableChild(search);
        addDrawableChild(WarehouseButton.builder(Text.literal("Все / доступные"),b->{availableOnly=!availableOnly;page=0;}).dimensions(left+10,top+48,w-20,18).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("<"),b->page=Math.max(0,page-1)).dimensions(left+10,top+h-22,25,18).build());
        addDrawableChild(WarehouseButton.builder(Text.literal(">"),b->{if((page+1)*columns*rows<filtered().size())page++;}).dimensions(left+40,top+h-22,25,18).build());
        addDrawableChild(WarehouseButton.builder(Text.literal("Верстак"),b->close()).dimensions(left+w-82,top+h-22,72,18).build());
    }
    private Map<String,Long> stock(){
        Map<String,Long> stock=new HashMap<>();
        if(client.player!=null)for(int i=0;i<36;i++){var s=client.player.getInventory().getStack(i);if(!s.isEmpty())stock.merge(RecipeStore.matchKey(s),(long)s.getCount(),Long::sum);}
        return stock;
    }
    private List<RecipeDefinition> filtered(){
        String query=search==null?"":search.getText().toLowerCase(Locale.ROOT);
        var stock=stock();
        return CraftAssistantClient.STORE.all().stream().filter(r->r.label().toLowerCase(Locale.ROOT).contains(query)||r.output().getName().getString().toLowerCase(Locale.ROOT).contains(query))
            .filter(r->!availableOnly||CraftPlanner.directCrafts(r,stock)>0).toList();
    }
    @Override public void render(DrawContext c,int mx,int my,float delta){
        renderBackground(c);int w=Math.min(260,width-16),h=Math.min(210,height-12);
        c.fill(left,top,left+w,top+h,0xF0242933);
        c.drawCenteredTextWithShadow(textRenderer,title,width/2,top+8,0xFFFFFF);
        super.render(c,mx,my,delta);
        var list=filtered();var stock=stock();int per=columns*rows;
        page=Math.min(page,Math.max(0,(list.size()-1)/per));
        RecipeDefinition hovered=null;
        for(int i=0;i<per&&page*per+i<list.size();i++){
            var r=list.get(page*per+i);int x=left+10+i%columns*25,y=top+68+i/columns*25;
            boolean ready=CraftPlanner.directCrafts(r,stock)>0;
            c.fill(x,y,x+23,y+23,ready?0xFF426A4E:0xFF494E59);
            c.drawItem(r.output(),x+3,y+3);
            if(mx>=x&&mx<x+23&&my>=y&&my<y+23)hovered=r;
        }
        c.drawTextWithShadow(textRenderer,(page+1)+"/"+Math.max(1,(list.size()+per-1)/per),left+72,top+h-17,0xFFFFFF);
        if(hovered!=null)c.drawTooltip(textRenderer,List.of(hovered.output().getName(),Text.literal("ЛКМ: заполнить; Shift+ЛКМ: крафт")),mx,my);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&mx>=left+10&&my>=top+68){
            int x=(int)(mx-left-10),y=(int)(my-top-68);
            if(x<columns*25&&y<rows*25&&x%25<23&&y%25<23){
                var list=filtered();int i=page*columns*rows+y/25*columns+x/25;
                if(i<list.size()&&!CraftAssistantClient.SORTER.active()&&!CraftAssistantClient.AUTOMATION.isActive()&&!CraftAssistantClient.QUICK_AUTOMATION.isActive()){
                    var recipe=list.get(i);if(client.player==null||client.player.currentScreenHandler!=table.getScreenHandler())return true;
                    client.setScreen(table);
                    if(hasShiftDown())CraftAssistantClient.QUICK_AUTOMATION.armQuickCraft(client,recipe);
                    else CraftAssistantClient.QUICK_AUTOMATION.armPlacement(client,recipe);
                    return true;
                }
            }
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public void close(){client.setScreen(table);}
    @Override public boolean shouldPause(){return false;}
}
