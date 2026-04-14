package com.jcrawl.ui;

import com.jcrawl.model.LogEntry;
import com.jcrawl.model.LogEntry.LogLevel;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import java.io.File;
import java.io.PrintWriter;
import java.time.format.DateTimeFormatter;

public class LogView extends VBox {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final ObservableList<LogEntry> allEntries = FXCollections.observableArrayList();
    private final FilteredList<LogEntry> filteredEntries = new FilteredList<>(allEntries, p -> true);
    private final SortedList<LogEntry> sortedEntries;
    private final TableView<LogEntry> table;
    private Label countLabel;
    private VBox detailPanel;
    private Label detailUrl;
    private Label detailStatus;
    private Label detailType;
    private Label detailMessage;
    private Label detailSize;
    private Label detailDuration;

    private String activeFilter = "ALL";
    private String searchText = "";

    public LogView() {
        setSpacing(12);
        setPadding(new Insets(24));
        getStyleClass().add("content-area");

        // Toolbar
        HBox toolbar = buildToolbar();

        // Table
        table = buildTable();
        sortedEntries = new SortedList<>(filteredEntries);
        sortedEntries.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sortedEntries);
        VBox.setVgrow(table, Priority.ALWAYS);

        // Detail panel
        detailUrl = new Label();
        detailUrl.getStyleClass().add("mono");
        detailUrl.setStyle("-fx-font-size: 12px; -fx-text-fill: #000000;");
        detailUrl.setWrapText(true);

        detailStatus = new Label();
        detailStatus.setStyle("-fx-font-size: 12px;");

        detailType = new Label();
        detailType.getStyleClass().add("text-secondary");
        detailType.setStyle("-fx-font-size: 12px;");

        detailMessage = new Label();
        detailMessage.setStyle("-fx-font-size: 12px; -fx-text-fill: #000000;");
        detailMessage.setWrapText(true);

        detailSize = new Label();
        detailSize.getStyleClass().add("text-secondary");
        detailSize.setStyle("-fx-font-size: 12px;");

        detailDuration = new Label();
        detailDuration.getStyleClass().add("text-secondary");
        detailDuration.setStyle("-fx-font-size: 12px;");

        Button copyUrlBtn = new Button("Copy URL");
        copyUrlBtn.setOnAction(e -> {
            LogEntry sel = table.getSelectionModel().getSelectedItem();
            if (sel != null && sel.getUrl() != null) {
                ClipboardContent cc = new ClipboardContent();
                cc.putString(sel.getUrl());
                Clipboard.getSystemClipboard().setContent(cc);
            }
        });

        HBox detailRow1 = new HBox(16, new Label("URL:") {{ getStyleClass().add("text-muted"); setStyle("-fx-font-size: 12px;"); }}, detailUrl);
        HBox detailRow2 = new HBox(16,
                new Label("Status:") {{ getStyleClass().add("text-muted"); setStyle("-fx-font-size: 12px;"); }}, detailStatus,
                new Label("Type:") {{ getStyleClass().add("text-muted"); setStyle("-fx-font-size: 12px;"); }}, detailType,
                new Label("Size:") {{ getStyleClass().add("text-muted"); setStyle("-fx-font-size: 12px;"); }}, detailSize,
                new Label("Duration:") {{ getStyleClass().add("text-muted"); setStyle("-fx-font-size: 12px;"); }}, detailDuration
        );
        detailRow2.setAlignment(Pos.CENTER_LEFT);
        HBox detailRow3 = new HBox(16,
                new Label("Message:") {{ getStyleClass().add("text-muted"); setStyle("-fx-font-size: 12px;"); }}, detailMessage,
                new Region() {{ HBox.setHgrow(this, Priority.ALWAYS); }},
                copyUrlBtn
        );
        detailRow3.setAlignment(Pos.CENTER_LEFT);

        detailPanel = new VBox(8, detailRow1, detailRow2, detailRow3);
        detailPanel.getStyleClass().add("card");
        detailPanel.setPadding(new Insets(12, 16, 12, 16));
        detailPanel.setPrefHeight(120);
        detailPanel.setMinHeight(120);
        detailPanel.setMaxHeight(120);
        detailPanel.setVisible(false);
        detailPanel.setManaged(false);

        table.getSelectionModel().selectedItemProperty().addListener((obs, old, sel) -> {
            if (sel != null) {
                detailUrl.setText(sel.getUrl() != null ? sel.getUrl() : "");
                detailStatus.setText(sel.getStatusCode() > 0 ? String.valueOf(sel.getStatusCode()) : sel.getMessage());
                detailStatus.setStyle("-fx-font-size: 12px; -fx-text-fill: " + statusColor(sel.getStatusCode()) + ";");
                detailType.setText(sel.getContentType() != null ? sel.getContentType() : "");
                detailSize.setText(sel.getBytes() > 0 ? formatBytes(sel.getBytes()) : "");
                detailDuration.setText(sel.getDurationMs() > 0 ? sel.getDurationMs() + "ms" : "");
                detailMessage.setText(sel.getMessage() != null ? sel.getMessage() : "");
                detailPanel.setVisible(true);
                detailPanel.setManaged(true);
            } else {
                detailPanel.setVisible(false);
                detailPanel.setManaged(false);
            }
        });

        getChildren().addAll(toolbar, table, detailPanel);
    }

    // --- Public API ---

    public void addEntry(LogEntry entry) {
        allEntries.add(entry);
    }

    public ObservableList<LogEntry> getEntries() {
        return allEntries;
    }

    public void setSharedEntries(ObservableList<LogEntry> shared) {
        // Mirror shared entries into our own list for filtering
        shared.addListener((javafx.collections.ListChangeListener<LogEntry>) c -> {
            while (c.next()) {
                if (c.wasAdded()) {
                    allEntries.addAll(c.getAddedSubList());
                }
            }
        });
    }

    // --- Toolbar ---

    private HBox buildToolbar() {
        ToggleGroup filterGroup = new ToggleGroup();

        ToggleButton allBtn = filterToggle("All", "ALL", filterGroup);
        ToggleButton successBtn = filterToggle("Success", "SUCCESS", filterGroup);
        ToggleButton errorsBtn = filterToggle("Errors", "ERROR", filterGroup);
        ToggleButton redirectBtn = filterToggle("Redirects", "REDIRECT", filterGroup);
        ToggleButton retryBtn = filterToggle("Retries", "RETRY", filterGroup);
        allBtn.setSelected(true);

        TextField searchField = new TextField();
        searchField.setPromptText("Search URLs...");
        searchField.getStyleClass().add("search-field");
        searchField.setPrefWidth(200);
        searchField.textProperty().addListener((obs, o, n) -> {
            searchText = n != null ? n.toLowerCase() : "";
            applyFilter();
        });

        countLabel = new Label("0 entries");
        countLabel.getStyleClass().add("text-muted");
        countLabel.setStyle("-fx-font-size: 12px;");

        filteredEntries.predicateProperty().addListener((obs, o, n) -> updateCount());
        allEntries.addListener((javafx.collections.ListChangeListener<LogEntry>) c -> updateCount());

        Button clearBtn = new Button("Clear");
        clearBtn.getStyleClass().add("danger");
        clearBtn.setOnAction(e -> allEntries.clear());

        Button exportBtn = new Button("Export CSV");
        exportBtn.setOnAction(e -> exportLog());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox toolbar = new HBox(8, allBtn, successBtn, errorsBtn, redirectBtn, retryBtn,
                searchField, spacer, countLabel, clearBtn, exportBtn);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        return toolbar;
    }

    private ToggleButton filterToggle(String text, String filter, ToggleGroup group) {
        ToggleButton btn = new ToggleButton(text);
        btn.setToggleGroup(group);
        btn.getStyleClass().add("filter-toggle");
        btn.setOnAction(e -> {
            if (btn.isSelected()) {
                activeFilter = filter;
            } else {
                activeFilter = "ALL";
            }
            applyFilter();
        });
        return btn;
    }

    private void applyFilter() {
        filteredEntries.setPredicate(entry -> {
            boolean matchFilter = activeFilter.equals("ALL") || entry.getLevel().name().equals(activeFilter);
            boolean matchSearch = searchText.isEmpty() ||
                    (entry.getUrl() != null && entry.getUrl().toLowerCase().contains(searchText));
            return matchFilter && matchSearch;
        });
    }

    private void updateCount() {
        int shown = filteredEntries.size();
        int total = allEntries.size();
        if (shown == total) {
            countLabel.setText(total + " entries");
        } else {
            countLabel.setText("Showing " + shown + " of " + total + " entries");
        }
    }

    // --- Table ---

    @SuppressWarnings("unchecked")
    private TableView<LogEntry> buildTable() {
        TableView<LogEntry> tv = new TableView<>();
        tv.setPlaceholder(new Label("No log entries yet"));
        tv.getStyleClass().add("log-table");

        // Time column
        TableColumn<LogEntry, String> timeCol = new TableColumn<>("Time");
        timeCol.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getTimestamp().format(TIME_FMT)));
        timeCol.setPrefWidth(80);
        timeCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setGraphic(null); return; }
                setText(item);
                getStyleClass().removeAll("mono");
                getStyleClass().add("mono");
                setStyle("-fx-text-fill: #000000; -fx-font-size: 11px;");
            }
        });

        // Status icon column
        TableColumn<LogEntry, LogLevel> statusCol = new TableColumn<>("   ");
        statusCol.setCellValueFactory(cd -> new javafx.beans.property.SimpleObjectProperty<>(cd.getValue().getLevel()));
        statusCol.setPrefWidth(50);
        statusCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(LogLevel item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); return; }
                setText(iconFor(item));
                setStyle("-fx-text-fill: " + colorFor(item) + "; -fx-font-size: 13px; -fx-alignment: CENTER;");
            }
        });

        // URL column
        TableColumn<LogEntry, String> urlCol = new TableColumn<>("URL");
        urlCol.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getUrl()));
        urlCol.setPrefWidth(400);
        urlCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setTooltip(null); return; }
                String display = item.length() > 80 ? item.substring(0, 38) + "..." + item.substring(item.length() - 38) : item;
                setText(display);
                setTooltip(new Tooltip(item));
                getStyleClass().removeAll("mono");
                getStyleClass().add("mono");
                setStyle("-fx-font-size: 11px; -fx-text-fill: #000000;");
            }
        });

        // Status code column
        TableColumn<LogEntry, Number> codeCol = new TableColumn<>("Code");
        codeCol.setCellValueFactory(cd -> new javafx.beans.property.SimpleIntegerProperty(cd.getValue().getStatusCode()));
        codeCol.setPrefWidth(60);
        codeCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Number item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.intValue() == 0) { setText(null); return; }
                int code = item.intValue();
                setText(String.valueOf(code));
                setStyle("-fx-text-fill: " + statusColor(code) + "; -fx-font-size: 12px; -fx-alignment: CENTER; -fx-font-weight: bold;");
            }
        });

        // Size column
        TableColumn<LogEntry, Number> sizeCol = new TableColumn<>("Size");
        sizeCol.setCellValueFactory(cd -> new javafx.beans.property.SimpleLongProperty(cd.getValue().getBytes()));
        sizeCol.setPrefWidth(75);
        sizeCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Number item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.longValue() == 0) { setText(null); return; }
                setText(formatBytes(item.longValue()));
                setStyle("-fx-text-fill: #000000; -fx-font-size: 11px; -fx-alignment: CENTER-RIGHT;");
            }
        });

        // Duration column
        TableColumn<LogEntry, Number> durCol = new TableColumn<>("Time");
        durCol.setCellValueFactory(cd -> new javafx.beans.property.SimpleLongProperty(cd.getValue().getDurationMs()));
        durCol.setPrefWidth(65);
        durCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Number item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.longValue() == 0) { setText(null); return; }
                setText(item.longValue() + "ms");
                setStyle("-fx-text-fill: #000000; -fx-font-size: 11px; -fx-alignment: CENTER-RIGHT;");
            }
        });

        tv.getColumns().addAll(timeCol, statusCol, urlCol, codeCol, sizeCol, durCol);
        tv.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        return tv;
    }

    // --- Export ---

    private void exportLog() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Log");
        chooser.setInitialFileName("jcrawl-log.csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) return;
        try (PrintWriter pw = new PrintWriter(file)) {
            pw.println("timestamp,level,url,status_code,size_bytes,duration_ms,message");
            for (LogEntry e : allEntries) {
                pw.printf("%s,%s,\"%s\",%d,%d,%d,\"%s\"%n",
                        e.getTimestamp().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                        e.getLevel(), esc(e.getUrl()), e.getStatusCode(),
                        e.getBytes(), e.getDurationMs(), esc(e.getMessage()));
            }
        } catch (Exception ex) {
            System.err.println("Export failed: " + ex.getMessage());
        }
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\"", "\"\"");
    }

    // --- Helpers ---

    private static String iconFor(LogLevel level) {
        switch (level) {
            case SUCCESS:  return "\u2713";
            case ERROR:    return "\u2717";
            case REDIRECT: return "\u2192";
            case RETRY:    return "\u21BB";
            case WARNING:  return "\u26A0";
            case INFO:     return "\u2022";
            default:       return "\u2022";
        }
    }

    private static String colorFor(LogLevel level) {
        switch (level) {
            case SUCCESS:  return "#000000";
            case ERROR:    return "#000000";
            case REDIRECT: return "#000000";
            case RETRY:    return "#000000";
            case WARNING:  return "#000000";
            case INFO:     return "#000000";
            default:       return "#000000";
        }
    }

    private static String statusColor(int code) {
        if (code >= 200 && code < 300) return "#000000";
        if (code >= 300 && code < 400) return "#000000";
        if (code >= 400 && code < 500) return "#000000";
        if (code >= 500) return "#000000";
        return "#000000";
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }

}
