package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.data.RecipeDefinition;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Main configuration screen. */
public final class CraftAssistantScreen extends Screen {
    private int selectedIndex;
    private TextFieldWidget labelField;
    private TextFieldWidget groupField;
    private TextFieldWidget levelField;
    private TextFieldWidget amountField;
    private String localMessage = "";

    public CraftAssistantScreen() {
        super(Text.literal("Craft Assistant"));
        this.selectedIndex = Math.max(0, CraftAssistantClient.STORE.size() - 1);
    }

    @Override
    protected void init() {
        int center = width / 2;
        int left = center - 150;

        labelField = new TextFieldWidget(textRenderer, left, 92, 190, 20, Text.literal("Название"));
        labelField.setMaxLength(64);
        groupField = new TextFieldWidget(textRenderer, left, 136, 190, 20, Text.literal("Группа"));
        groupField.setMaxLength(48);
        levelField = new TextFieldWidget(textRenderer, left + 205, 136, 95, 20, Text.literal("Уровень"));
        levelField.setMaxLength(8);
        levelField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,6}"));
        amountField = new TextFieldWidget(textRenderer, left + 205, 92, 95, 20, Text.literal("Количество"));
        amountField.setMaxLength(10);
        amountField.setText("1");
        amountField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,9}"));

        addDrawableChild(labelField);
        addDrawableChild(groupField);
        addDrawableChild(levelField);
        addDrawableChild(amountField);

        addDrawableChild(ButtonWidget.builder(Text.literal("◀ Пред."), button -> changeSelection(-1))
                .dimensions(left, 58, 90, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("След. ▶"), button -> changeSelection(1))
                .dimensions(left + 100, 58, 90, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Сохранить"), button -> saveMetadata())
                .dimensions(left + 205, 58, 95, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Удалить"), button -> deleteSelected())
                .dimensions(left, 174, 90, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("СТАРТ"), button -> start())
                .dimensions(left + 100, 174, 95, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("СТОП"), button -> CraftAssistantClient.AUTOMATION.stop(client))
                .dimensions(left + 205, 174, 95, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Закрыть"), button -> close())
                .dimensions(center - 45, 205, 90, 20).build());

        loadSelectedFields();
    }

    private void changeSelection(int offset) {
        int count = CraftAssistantClient.STORE.size();
        if (count == 0) return;
        selectedIndex = (selectedIndex + offset + count) % count;
        localMessage = "";
        loadSelectedFields();
    }

    private void loadSelectedFields() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            labelField.setText("");
            groupField.setText("default");
            levelField.setText("0");
            return;
        }
        labelField.setText(recipe.label());
        groupField.setText(recipe.group());
        levelField.setText(Integer.toString(recipe.level()));
    }

    private boolean saveMetadata() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            localMessage = "Сначала запиши рецепт клавишей R у верстака.";
            return false;
        }
        int level;
        try {
            level = levelField.getText().isBlank() ? 0 : Integer.parseInt(levelField.getText());
        } catch (NumberFormatException exception) {
            localMessage = "Уровень должен быть числом.";
            return false;
        }
        CraftAssistantClient.STORE.update(selectedIndex, labelField.getText(), groupField.getText(), level);
        localMessage = "Настройки рецепта сохранены.";
        return true;
    }

    private void deleteSelected() {
        if (CraftAssistantClient.STORE.get(selectedIndex) == null) return;
        CraftAssistantClient.STORE.remove(selectedIndex);
        selectedIndex = Math.max(0, Math.min(selectedIndex, CraftAssistantClient.STORE.size() - 1));
        loadSelectedFields();
        localMessage = "Рецепт удалён.";
    }

    private void start() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            localMessage = "Нет сохранённых рецептов. Запиши рецепт у верстака клавишей R.";
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(amountField.getText());
            if (amount < 1 || amount > 1_000_000) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            localMessage = "Количество: целое число от 1 до 1 000 000.";
            return;
        }
        if (!saveMetadata()) return;
        CraftAssistantClient.AUTOMATION.arm(client, recipe, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (labelField != null) labelField.tick();
        if (groupField != null) groupField.tick();
        if (levelField != null) levelField.tick();
        if (amountField != null) amountField.tick();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        super.render(context, mouseX, mouseY, delta);
        int center = width / 2;
        int left = center - 150;
        context.drawCenteredTextWithShadow(textRenderer, title, center, 18, 0xFFFFFF);

        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);
        String selectedName = selected == null ? "Рецепты не записаны" : selected.output().getName().getString()
                + " × " + selected.output().getCount();
        context.drawCenteredTextWithShadow(textRenderer,
                "Рецепт " + (CraftAssistantClient.STORE.size() == 0 ? 0 : selectedIndex + 1)
                        + "/" + CraftAssistantClient.STORE.size() + ": " + selectedName,
                center, 42, 0xE0E0E0);

        context.drawTextWithShadow(textRenderer, "Название / метка", left, 82, 0xCFCFCF);
        context.drawTextWithShadow(textRenderer, "Группа", left, 126, 0xCFCFCF);
        context.drawTextWithShadow(textRenderer, "Уровень", left + 205, 126, 0xCFCFCF);
        context.drawTextWithShadow(textRenderer, "Количество", left + 205, 82, 0xCFCFCF);

        context.drawTextWithShadow(textRenderer, "Рецептов сохранено: " + CraftAssistantClient.STORE.size(),
                left, 238, 0xA0A0A0);
        context.drawTextWithShadow(textRenderer, "Статус: " + CraftAssistantClient.AUTOMATION.status(),
                left, 252, 0xA0A0A0);
        context.drawTextWithShadow(textRenderer, "R — записать рецепт в открытом верстаке 3×3", left, 270, 0xA0A0A0);
        context.drawTextWithShadow(textRenderer, "G — открыть меню, H — аварийная остановка", left, 284, 0xA0A0A0);
        if (!localMessage.isBlank()) {
            context.drawTextWithShadow(textRenderer, localMessage, left, 302, 0xFFFF55);
        }
        if (!CraftAssistantClient.AUTOMATION.lastError().isBlank()) {
            context.drawTextWithShadow(textRenderer, "Последняя ошибка: " + CraftAssistantClient.AUTOMATION.lastError(),
                    left, 316, 0xFF7777);
        }
    }

    @Override
    public boolean shouldPause() { return false; }
}
