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

public final class CraftAssistantScreen extends Screen {
    private static final int MAX_PANEL_WIDTH = 900;
    private static final int MAX_PANEL_HEIGHT = 500;
    private static final int ROW_HEIGHT = 32;

    private int panelX, panelY, panelWidth, panelHeight;
    private int leftX, leftWidth, rightX, rightWidth;
    private int listTop, listBottom, visibleRows, listOffset;
    private int selectedIndex = -1;

    private final List<Integer> filteredIndices = new ArrayList<>();
    private TextFieldWidget searchField, labelField, groupField, levelField, amountField, radiusField;
    private ButtonWidget previousButton, nextButton, saveButton, deleteButton, startButton, stopButton;

    private String localMessage = "Запиши рецепт кнопкой над верстаком или клавишей R.";
    private int messageColor = 0xFFB8C7D9;

    public CraftAssistantScreen() {
        super(Text.literal("Craft Assistant"));
        selectedIndex = CraftAssistantClient.STORE.size() == 0 ? -1 : CraftAssistantClient.STORE.size() - 1;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(MAX_PANEL_WIDTH, width - 16);
        panelHeight = Math.min(MAX_PANEL_HEIGHT, height - 16);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;

        leftX = panelX + 12;
        leftWidth = Math.min(280, Math.max(190, (panelWidth - 54) * 38 / 100));
        rightX = leftX + leftWidth + 18;
        rightWidth = panelX + panelWidth - 12 - rightX;

        listTop = panelY + 112;
        listBottom = panelY + panelHeight - 80;
        visibleRows = Math.max(2, (listBottom - listTop) / ROW_HEIGHT);

        searchField = new TextFieldWidget(textRenderer, leftX + 8, panelY + 82,
                leftWidth - 16, 20, Text.literal("Поиск по названию, группе, уровню"));
        searchField.setMaxLength(80);
        searchField.setChangedListener(value -> {
            listOffset = 0;
            rebuildFilter();
        });
        addDrawableChild(searchField);

        int fieldRight = rightX + rightWidth - 12;
        labelField = new TextFieldWidget(textRenderer, rightX + 12, panelY + 112,
                rightWidth - 24, 20, Text.literal("Название"));
        labelField.setMaxLength(64);
        addDrawableChild(labelField);

        int levelWidth = Math.min(108, Math.max(84, rightWidth / 4));
        int groupWidth = Math.max(112, rightWidth - levelWidth - 34);
        groupField = new TextFieldWidget(textRenderer, rightX + 12, panelY + 168,
                groupWidth, 20, Text.literal("Группа"));
        groupField.setMaxLength(48);
        addDrawableChild(groupField);

        levelField = new TextFieldWidget(textRenderer, fieldRight - levelWidth, panelY + 168,
                levelWidth, 20, Text.literal("Уровень"));
        levelField.setMaxLength(8);
        levelField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,6}"));
        addDrawableChild(levelField);

        int amountWidth = Math.min(160, Math.max(110, rightWidth / 2 - 22));
        amountField = new TextFieldWidget(textRenderer, rightX + 12, panelY + 226,
                amountWidth, 20, Text.literal("Количество"));
        amountField.setMaxLength(10);
        amountField.setText("1");
        amountField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,9}"));
        addDrawableChild(amountField);

        radiusField = new TextFieldWidget(textRenderer, rightX + rightWidth - 112, panelY + 226,
                100, 20, Text.literal("Радиус"));
        radiusField.setMaxLength(2);
        radiusField.setText(Integer.toString(CraftAssistantClient.STORE.getChestSearchRadius()));
        radiusField.setTextPredicate(value -> value.isEmpty() || value.matches("\\d{0,2}"));
        addDrawableChild(radiusField);

        int pageY = panelY + panelHeight - 70;
        previousButton = addDrawableChild(ButtonWidget.builder(Text.literal("‹ Назад"), button -> {
            listOffset = Math.max(0, listOffset - visibleRows);
            updateListButtons();
        }).dimensions(leftX + 8, pageY, 74, 20).build());
        nextButton = addDrawableChild(ButtonWidget.builder(Text.literal("Вперёд ›"), button -> {
            listOffset = Math.min(maxListOffset(), listOffset + visibleRows);
            updateListButtons();
        }).dimensions(leftX + 88, pageY, 82, 20).build());

        saveButton = addDrawableChild(ButtonWidget.builder(Text.literal("Сохранить"), button -> saveSettings())
                .dimensions(rightX + 12, panelY + 288, Math.min(150, rightWidth / 2 - 18), 22).build());
        deleteButton = addDrawableChild(ButtonWidget.builder(Text.literal("Удалить рецепт"), button -> deleteSelected())
                .dimensions(rightX + 170, panelY + 288, Math.min(132, rightWidth - 182), 22).build());

        int actionGap = 10;
        int actionWidth = Math.max(96, (rightWidth - 24 - actionGap) / 2);
        startButton = addDrawableChild(ButtonWidget.builder(Text.literal("▶  НАЧАТЬ"), button -> start())
                .dimensions(rightX + 12, panelY + 326, actionWidth, 25).build());
        stopButton = addDrawableChild(ButtonWidget.builder(Text.literal("■  СТОП"), button ->
                        CraftAssistantClient.AUTOMATION.stop(client))
                .dimensions(rightX + 12 + actionWidth + actionGap, panelY + 326, actionWidth, 25).build());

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
            String name = recipe.output().getName().getString();
            String haystack = (recipe.label() + " " + recipe.group() + " " + recipe.level() + " " + name)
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
        showMessage("Рецепт выбран. Измени настройки справа или нажми «Начать».", 0xFFB8C7D9);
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
            if (radius < 1 || radius > 6) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            showMessage("Радиус поиска должен быть от 1 до 6 блоков.", 0xFFFF7777);
            return;
        }

        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        int level = 0;
        if (recipe != null) {
            try {
                level = levelField.getText().isBlank() ? 0 : Integer.parseInt(levelField.getText());
            } catch (NumberFormatException exception) {
                showMessage("Уровень должен быть целым числом.", 0xFFFF7777);
                return;
            }
        }

        CraftAssistantClient.STORE.setChestSearchRadius(radius);
        if (recipe != null) {
            CraftAssistantClient.STORE.update(selectedIndex, labelField.getText(), groupField.getText(), level);
            rebuildFilter();
        }
        showMessage("Сохранено. Поиск контейнеров: радиус " + radius + " блоков.", 0xFF79D7A5);
        updateActionButtons();
    }

    private void deleteSelected() {
        if (CraftAssistantClient.STORE.get(selectedIndex) == null) return;
        CraftAssistantClient.STORE.remove(selectedIndex);
        selectedIndex = CraftAssistantClient.STORE.size() == 0
                ? -1 : Math.min(selectedIndex, CraftAssistantClient.STORE.size() - 1);
        rebuildFilter();
        loadSelectedFields();
        showMessage("Рецепт удалён.", 0xFFFFCC66);
        updateActionButtons();
    }

    private void start() {
        RecipeDefinition recipe = CraftAssistantClient.STORE.get(selectedIndex);
        if (recipe == null) {
            showMessage("Сначала выбери рецепт слева.", 0xFFFFCC66);
            return;
        }
        int amount;
        try {
            amount = Integer.parseInt(amountField.getText());
            if (amount < 1 || amount > 1_000_000) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            showMessage("Количество должно быть от 1 до 1 000 000.", 0xFFFF7777);
            return;
        }
        saveSettings();
        CraftAssistantClient.AUTOMATION.arm(client, CraftAssistantClient.STORE.get(selectedIndex), amount);
        showMessage("Задача рассчитана. Следи за сообщениями и статусом.", 0xFF79D7A5);
        updateActionButtons();
    }

    private void showMessage(String message, int color) {
        localMessage = message;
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
        context.fill(leftX, panelY + 58, leftX + leftWidth, bottom - 12, 0xFF111A25);
        context.fill(rightX, panelY + 58, right - 12, bottom - 12, 0xFF111A25);

        context.drawTextWithShadow(textRenderer, "CRAFT ASSISTANT", panelX + 14, panelY + 12, 0xFFFFFFFF);
        context.drawTextWithShadow(textRenderer, "Библиотека рецептов · пакетный крафт · поиск ресурсов",
                panelX + 14, panelY + 30, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "G — меню · H — стоп",
                right - 150, panelY + 20, 0xFF9BAEC3);

        context.drawTextWithShadow(textRenderer, "МОИ РЕЦЕПТЫ", leftX + 8, panelY + 67, 0xFFEAF2FA);
        String count = filteredIndices.size() + " / " + CraftAssistantClient.STORE.size();
        context.drawTextWithShadow(textRenderer, count,
                leftX + leftWidth - textRenderer.getWidth(count) - 8, panelY + 67, 0xFF7F93A9);
        context.drawTextWithShadow(textRenderer, "ПАРАМЕТРЫ И ЗАПУСК", rightX + 12, panelY + 67, 0xFFEAF2FA);

        for (int row = 0; row < visibleRows; row++) {
            int indexInList = listOffset + row;
            if (indexInList >= filteredIndices.size()) break;
            int recipeIndex = filteredIndices.get(indexInList);
            RecipeDefinition recipe = CraftAssistantClient.STORE.get(recipeIndex);
            int y = listTop + row * ROW_HEIGHT;
            boolean selected = recipeIndex == selectedIndex;
            boolean hovered = mouseX >= leftX + 6 && mouseX <= leftX + leftWidth - 6
                    && mouseY >= y && mouseY < y + ROW_HEIGHT - 2;
            context.fill(leftX + 6, y, leftX + leftWidth - 6, y + ROW_HEIGHT - 2,
                    selected ? 0xFF24435F : hovered ? 0xFF1E2C3B : 0xFF17222E);
            if (selected) context.fill(leftX + 6, y, leftX + 9, y + ROW_HEIGHT - 2, 0xFF56A6F5);
            ItemStack output = recipe.output();
            context.drawItem(output, leftX + 13, y + 7);
            String label = recipe.label().isBlank() ? output.getName().getString() : recipe.label();
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(label, leftWidth - 62),
                    leftX + 38, y + 4, 0xFFEAF2FA);
            String details = recipe.group() + " · ур. " + recipe.level() + " · ×" + output.getCount();
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(details, leftWidth - 52),
                    leftX + 38, y + 17, 0xFF8FA3B8);
        }

        if (filteredIndices.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    CraftAssistantClient.STORE.size() == 0 ? "Рецептов пока нет" : "Ничего не найдено",
                    leftX + leftWidth / 2, listTop + 50, 0xFF9BAEC3);
            context.drawCenteredTextWithShadow(textRenderer, "Запиши рецепт у верстака клавишей R",
                    leftX + leftWidth / 2, listTop + 67, 0xFF73869A);
        }

        String pageText = filteredIndices.isEmpty() ? "0 рецептов" :
                (listOffset + 1) + "–" + Math.min(filteredIndices.size(), listOffset + visibleRows)
                        + " из " + filteredIndices.size();
        context.drawTextWithShadow(textRenderer, pageText,
                leftX + 180, panelY + panelHeight - 64, 0xFF73869A);

        RecipeDefinition selected = CraftAssistantClient.STORE.get(selectedIndex);
        if (selected != null) {
            context.drawItem(selected.output(), rightX + 14, panelY + 82);
            String outputName = selected.output().getName().getString();
            context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(outputName, rightWidth - 54),
                    rightX + 38, panelY + 86, 0xFFFFFFFF);
        } else {
            context.drawTextWithShadow(textRenderer, "Выбери рецепт в списке слева",
                    rightX + 12, panelY + 87, 0xFF9BAEC3);
        }

        context.drawTextWithShadow(textRenderer, "Название рецепта", rightX + 12, panelY + 96, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Группа", rightX + 12, panelY + 152, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Уровень", rightX + rightWidth - 124, panelY + 152, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Количество", rightX + 12, panelY + 210, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "Радиус (блоки)", rightX + rightWidth - 112, panelY + 210, 0xFF9BAEC3);

        context.drawTextWithShadow(textRenderer, "При нехватке ресурсов мод ищет их в сундуках,",
                rightX + 12, panelY + 258, 0xFF9BAEC3);
        context.drawTextWithShadow(textRenderer, "бочках и шалкерах рядом с игроком.",
                rightX + 12, panelY + 272, 0xFF9BAEC3);

        context.drawTextWithShadow(textRenderer, "СТАТУС: " + CraftAssistantClient.AUTOMATION.status(),
                rightX + 12, panelY + panelHeight - 82, 0xFF79D7A5);
        context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(localMessage, rightWidth - 24),
                rightX + 12, panelY + panelHeight - 64, messageColor);

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() { return false; }
}
