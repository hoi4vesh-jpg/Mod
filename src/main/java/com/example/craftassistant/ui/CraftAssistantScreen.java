package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.data.RecipeDefinition;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compact, responsive recipe library. Coordinates are computed from the actual
 * scaled Minecraft window size, all dynamic text is clipped to its panel.
 */
public final class CraftAssistantScreen extends Screen {
    private static final int MAX_WIDTH = 760;
    private static final int MAX_HEIGHT = 440;
    private static final int ROW_HEIGHT = 31;

    private int panelX, panelY, panelWidth, panelHeight;
    private int leftX, leftWidth, rightX, rightWidth;
    private int listTop, listBottom, visibleRows, listOffset;
    private int selectedIndex = -1;

    private final List<Integer> filteredIndices = new ArrayList<>();
    private TextFieldWidget searchField, labelField, groupField, levelField, amountField, radiusField;
    private ButtonWidget previousButton, nextButton, saveButton, deleteButton, startButton, stopButton;

    private String message = "Запиши рецепт кнопкой в окне верстака или клавишей R.";
    private int messageColor = 0xFFB8C7D9;

    public CraftAssistantScreen() {
        super(Text.literal("Craft Assistant"));
        selectedIndex = CraftAssistantClient.STORE.size() == 0 ? -1 : CraftAssistantClient.STORE.size() - 1;
    }

    @Override
    protected void init() {
        panelWidth = Math.max(320, Math.min(MAX_WIDTH, width - 20));
        panelHeight = Math.max(300, Math.min(MAX_HEIGHT, height - 20));
        panelWidth = Math.min(panelWidth, width - 12);
        panelHeight = Math.min(panelHeight, height - 12);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;

        leftX = panelX + 12;
        leftWidth = Math.min(226, Math.max(172, (panelWidth - 54) * 34 / 100));
        rightX = leftX + leftWidth + 16;
        rightWidth = Math.max(120, panelX + panelWidth - 12 - rightX);

        listTop = panelY + 110;
        listBottom = panelY + panelHeight - 78;
        visibleRows = Math.max(2, (listBottom - listTop) / ROW_HEIGHT);

        searchField = new TextFieldWidget(textRenderer, leftX + 8, panelY + 80,
                leftWidth - 16, 20, Text.literal("Поиск рецептов"));
        searchField.setMaxLength(80);
        searchField.setChangedListener(value -> {
            listOffset = 0;
            rebuildFilter();
        });
        addDrawableChild(searchField);

        int fieldRight = rightX + rightWidth - 12;
        int labelWidth = Math.max(96, rightWidth - 24);
        labelField = new TextFieldWidget(textRenderer, rightX + 12, panelY + 119,
                labelWidth, 20, Text.literal("Название"));
        labelField.setMaxLength(64);
        addDrawableChild(labelField);

        int levelWidth = Math.min(100, Math.max(72, rightWidth / 4));
        int groupWidth = Math.max(90, rightWidth - levelWidth - 38);
        groupField = new TextFieldWidget(textRenderer, rightX + 12, panelY + 173,
                groupWidth, 20, Text.literal("Группа"));
        groupField.setMaxLength(48);
        addDrawableChild(groupField);

        levelField = new TextFieldWidget(textRenderer, fieldRight - levelWidth, panelY + 173,
                levelWidth, 20, Text.literal("Уровень"));
        levelField.setMaxLength(8);
        levelField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,6}"));
        addDrawableChild(levelField);

        int amountWidth = Math.min(145, Math.max(90, rightWidth / 3));
        amountField = new TextFieldWidget(textRenderer, rightX + 12, panelY + 226,
                amountWidth, 20, Text.literal("Количество"));
        amountField.setMaxLength(10);
        amountField.setText("1");
        amountField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,9}"));
        addDrawableChild(amountField);

        int radiusWidth = Math.min(84, Math.max(65, rightWidth / 5));
        radiusField = new TextFieldWidget(textRenderer, fieldRight - radiusWidth, panelY + 226,
                radiusWidth, 20, Text.literal("Радиус"));
        radiusField.setMaxLength(2);
        radiusField.setText(Integer.toString(CraftAssistantClient.STORE.getChestSearchRadius()));
        radiusField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,2}"));
        addDrawableChild(radiusField);

        int footerY = panelY + panelHeight - 65;
        previousButton = addDrawableChild(ButtonWidget.builder(Text.literal("‹"), button -> {
            listOffset = Math.max(0, listOffset - visibleRows);
            updateListButtons();
        }).dimensions(leftX + 8, footerY, 28, 20).build());
        nextButton = addDrawableChild(ButtonWidget.builder(Text.literal("›"), button -> {
            listOffset = Math.min(maxListOffset(), listOffset + visibleRows);
            updateListButtons();
        }).dimensions(leftX + 42, footerY, 28, 20).build());

        int halfWidth = Math.max(76, (rightWidth - 34) / 2);
        saveButton = addDrawableChild(ButtonWidget.builder(Text.literal("Сохранить"), button -> saveSettings())
                .dimensions(rightX + 12, panelY + 269, halfWidth, 22).build());
        deleteButton = addDrawableChild(ButtonWidget.builder(Text.literal("Удалить"), button -> deleteSelected())
                .dimensions(rightX + 22 + halfWidth, panelY + 269, halfWidth, 22).build());

        startButton = addDrawableChild(ButtonWidget.builder(Text.literal("▶  НАЧАТЬ"), button -> start())
                .dimensions(rightX + 12, panelY + 306, halfWidth, 25).build());
        stopButton = addDrawableChild(ButtonWidget.builder(Text.literal("■  СТОП"), button ->
                        CraftAssistantClient.AUTOMATION.stop(client))
                .dimensions(rightX + 22 + halfWidth, panelY + 306, halfWidth, 25).build());

        rebuildFilter();
        loadSelectedFields();
        updateListButtons();
        updateActionButtons();
    }

    private int maxListOffset() { return Math.max(0, filteredIndices.size() - visibleRows); }

    private void rebuildFilter() {
        filteredIndices.clear();
        String query = searchField == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < CraftAssistantClient.STORE.size(); i++) {
            RecipeDefinition recipe = CraftAssistantClient.STORE.get(i);
            String outputName = recipe.output().getName().getString();
            String haystack = (recipe.label() + " " + recipe.group() + " " + recipe.level() + " " + outputName)
                    .toLowerCase(Locale.ROOT);
            if (query.isEmpty() || haystack.contains(query)) filteredIndices.add(i);
        }
        listOffset = Math.min(listOffset, maxListOffset());
        if (!filteredIndices.contains(selectedIndex)) {
            selectedIndex = filteredIndices.isEmpty() ? -1 : filteredIndices.get(0);
            if (labelField != null) loadSelectedFields();
        }
        updateListButtons();
    }

    private void updateListButtons() {
        if (previousButton != null) previousButton.active = listOffset > 0;
        if (nextButton != null) nextButton.active = listOffset < maxListOffset();
    }

    private void updateActionButtons() {
        boolean hasSelection = CraftAssistantClient.STORE.get(selectedIndex) != null;
        if (saveButton != null) saveButton.active = true;
        if (deleteButton != null) deleteButton.active = hasSelection;
        if (startButton != null) startButton.active = hasSelection && !CraftAssistantClient.AUTOMATION.isActive();
        if (stopButton != null) stopButton.active = CraftAssistantClient.AUTOMATION.isActive();
    }

    private void selectRecipe(int index) {
        selectedIndex = index;
        loadSelectedFields();
        setMessage("Рецепт выбран. Настрой параметры и нажми «Начать».", 0xFFB8C7D9);
        updateActionButtons();
    }

    private void loadSelectedFields() {
        if (labelField == null) return;
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            labelField.setText("");
            groupField.setText("default");
            levelField.setText("0");
        } else {
            labelField.setText(recipe.label());
            groupField.setText(recipe.group());
            levelField.setText(Integer.toString(recipe.level()));
        }
    }

    private void saveSettings() {
        int radius;
        try {
            radius = Integer.parseInt(radiusField.getText());
            if (radius < 1 || radius > 5) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            setMessage("Радиус должен быть от 1 до 5 блоков.", 0xFFFF7777);
            return;
        }

        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        int level = 0;
        if (recipe != null) {
            try {
                level = levelField.getText().isBlank() ? 0 : Integer.parseInt(levelField.getText());
            } catch (NumberFormatException exception) {
                setMessage("Уровень должен быть целым числом.", 0xFFFF7777);
                return;
            }
        }

        CraftAssistantClient.STORE.setChestSearchRadius(radius);
        if (recipe != null) {
            CraftAssistantClient.STORE.update(selectedIndex, labelField.getText(), groupField.getText(), level);
            rebuildFilter();
        }
        setMessage("Настройки сохранены. Радиус контейнеров: " + radius + " блоков.", 0xFF79D7A5);
        updateActionButtons();
    }

    private void deleteSelected() {
        if (CraftAssistantClient.STORE.get(selectedIndex) == null) return;
        CraftAssistantClient.STORE.remove(selectedIndex);
        selectedIndex = CraftAssistantClient.STORE.size() == 0
                ? -1 : Math.min(selectedIndex, CraftAssistantClient.STORE.size() - 1);
        rebuildFilter();
        loadSelectedFields();
        setMessage("Рецепт удалён.", 0xFFFFCC66);
        updateActionButtons();
    }

    private void start() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            setMessage("Сначала выбери рецепт слева.", 0xFFFFCC66);
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(amountField.getText());
            if (amount < 1 || amount > 1_000_000) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            setMessage("Количество должно быть от 1 до 1 000 000.", 0xFFFF7777);
            return;
        }
        saveSettings();
        CraftAssistantClient.AUTOMATION.arm(client, CraftAssistantClient.STORE.get(selectedIndex), amount);
        setMessage("Задача передана автоматизатору. Следи за статусом.", 0xFF79D7A5);
        updateActionButtons();
    }

    private void setMessage(String value, int color) {
        message = value;
        messageColor = color;
    }

    private boolean isInsideList(double mouseX, double mouseY) {
        return mouseX >= leftX + 6 && mouseX <= leftX + leftWidth - 6
                && mouseY >= listTop && mouseY <= listBottom;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && isInsideList(mouseX, mouseY)) {
            int row = (int) ((mouseY - listTop) / ROW_HEIGHT);
            int visibleIndex = listOffset + row;
            if (row >= 0 && row < visibleRows && visibleIndex < filteredIndices.size()) {
                selectRecipe(filteredIndices.get(visibleIndex));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (isInsideList(mouseX, mouseY)) {
            listOffset = Math.max(0, Math.min(maxListOffset(), listOffset + (amount > 0 ? -2 : 2)));
            updateListButtons();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (searchField != null) searchField.tick();
        if (labelField != null) labelField.tick();
        if (groupField != null) groupField.tick();
        if (levelField != null) levelField.tick();
        if (amountField != null) amountField.tick();
        if (radiusField != null) radiusField.tick();
        updateActionButtons();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);

        int right = panelX + panelWidth;
        int bottom = panelY + panelHeight;
        context.fill(panelX - 2, panelY - 2, right + 2, bottom + 2, 0xFF080D14);
        context.fill(panelX, panelY, right, bottom, 0xF018222F);
        context.fill(panelX, panelY, right, panelY + 3, 0xFF56A6F5);
        context.fill(leftX, panelY + 56, leftX + leftWidth, bottom - 10, 0xFF111A25);
        context.fill(rightX, panelY + 56, right - 12, bottom - 10, 0xFF111A25);

        context.drawTextWithShadow(textRenderer, "CRAFT ASSISTANT", panelX + 14, panelY + 11, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Библиотека рецептов  •  Автоматизация",
                panelX + 14, panelY + 29, 0xFF9BAEC3);
        String hotkeys = "G — меню   H — стоп";
        context.drawTextWithShadow(textRenderer, hotkeys,
                right - textRenderer.getWidth(hotkeys) - 16, panelY + 18, 0xFF9BAEC3);

        context.drawTextWithShadow(textRenderer, "МОИ РЕЦЕПТЫ", leftX + 8, panelY + 66, 0xFFEAF2FA);
        String count = filteredIndices.size() + " / " + CraftAssistantClient.STORE.size();
        context.drawTextWithShadow(textRenderer, count,
                leftX + leftWidth - textRenderer.getWidth(count) - 8, panelY + 66, 0xFF7F93A9);
        context.drawTextWithShadow(textRenderer, "НАСТРОЙКИ И ЗАПУСК", rightX + 12, panelY + 66, 0xFFEAF2FA);

        for (int row = 0; row < visibleRows; row++) {
            int visibleIndex = listOffset + row;
            if (visibleIndex >= filteredIndices.size()) break;
            int recipeIndex = filteredIndices.get(visibleIndex);
            RecipeDefinition recipe = CraftAssistantClient.STORE.get(recipeIndex);
            int y = listTop + row * ROW_HEIGHT;
            boolean selected = recipeIndex == selectedIndex;
            boolean hovered = mouseX >= leftX + 6 && mouseX <= leftX + leftWidth - 6
                    && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;
            context.fill(leftX + 6, y, leftX + leftWidth - 6, y + ROW_HEIGHT - 2,
                    selected ? 0xFF24435F : hovered ? 0xFF1E2C3B : 0xFF17222E);
            if (selected) context.fill(leftX + 6, y, leftX + 9, y + ROW_HEIGHT - 2, 0xFF56A6F5);
            ItemStack output = recipe.output();
            context.drawItem(output, leftX + 12, y + 6);
            String title = recipe.label().isBlank() ? output.getName().getString() : recipe.label();
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(title, leftWidth - 57),
                    leftX + 36, y + 4, 0xFFEAF2FA);
            String details = recipe.group() + " · ур. " + recipe.level() + " · ×" + output.getCount();
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(details, leftWidth - 48),
                    leftX + 36, y + 17, 0xFF8FA3B8);
        }

        if (filteredIndices.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    CraftAssistantClient.STORE.size() == 0 ? "Рецептов пока нет" : "Ничего не найдено",
                    leftX + leftWidth / 2, listTop + 50, 0xFF9BAEC3);
            context.drawCenteredTextWithShadow(textRenderer, "Запиши рецепт у верстака",
                    leftX + leftWidth / 2, listTop + 67, 0xFF73869A);
        }

        String pageText = filteredIndices.isEmpty() ? "0 рецептов" :
                (listOffset + 1) + "–" + Math.min(filteredIndices.size(), listOffset + visibleRows)
                        + " / " + filteredIndices.size();
        context.drawTextWithShadow(textRenderer, pageText,
                leftX + 78, panelY + panelHeight - 59, 0xFF73869A);

        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);
        if (selected != null) {
            context.drawItem(selected.output(), rightX + 12, panelY + 79);
            String outputName = selected.output().getName().getString();
            context.drawTextWithShadow(textRenderer,
                    textRenderer.trimToWidth(outputName, rightWidth - 48),
                    rightX + 36, panelY + 84, 0xFFFFFFFF);
        } else {
            context.drawTextWithShadow(textRenderer, "Выбери рецепт в списке слева",
                    rightX + 12, panelY + 84, 0xFF9BAEC3);
        }

        context.drawTextWithShadow(textRenderer, "Название", rightX + 12, panelY + 103, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Группа", rightX + 12, panelY + 157, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Уровень", rightX + rightWidth - 112, panelY + 157, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Сколько создать", rightX + 12, panelY + 210, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Радиус сундуков", rightX + rightWidth - 112, panelY + 210, 0xFF9BAEC3);

        String help1 = "При нехватке мод проверяет сундуки, бочки и шалкеры";
        String help2 = "рядом с игроком. Контейнер должен быть доступен для открытия.";
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(help1, rightWidth - 24),
                rightX + 12, panelY + 252, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(help2, rightWidth - 24),
                rightX + 12, panelY + 265, 0xFF9BAEC3);

        String status = "СТАТУС: " + CraftAssistantClient.AUTOMATION.status();
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(status, rightWidth - 24),
                rightX + 12, panelY + panelHeight - 51, 0xFF79D7A5);
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(message, rightWidth - 24),
                rightX + 12, panelY + panelHeight - 34, messageColor);

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
