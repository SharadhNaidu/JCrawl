package com.jcrawl.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import java.io.File;
import java.io.PrintWriter;
import java.net.URI;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

public class SiteMapView extends VBox {

    private final TreeView<SiteNode> tree;
    private final TreeItem<SiteNode> root;
    private Label statsLabel;
    private String searchQuery = "";
    private int pageCount = 0;
    private int assetCount = 0;

    public SiteMapView() {
        setSpacing(12);
        setPadding(new Insets(24));
        getStyleClass().add("content-area");

        // Toolbar
        HBox toolbar = buildToolbar();

        // Tree
        root = new TreeItem<>(new SiteNode("Site Map", "", true, 0, "dir"));
        root.setExpanded(true);
        tree = new TreeView<>(root);
        tree.setShowRoot(true);
        tree.setCellFactory(tv -> new SiteTreeCell());
        VBox.setVgrow(tree, Priority.ALWAYS);

        // Stats
        statsLabel = new Label("Pages: 0 | Assets: 0 | Total: 0");
        statsLabel.getStyleClass().add("text-muted");
        statsLabel.setStyle("-fx-font-size: 12px;");

        getChildren().addAll(toolbar, tree);
    }

    // --- Public API ---

    public void addUrl(String url, String contentType, long size) {
        if (url == null || url.isBlank()) return;

        String type = guessType(url, contentType);
        boolean isPage = "html".equals(type);
        if (isPage) pageCount++;
        else assetCount++;

        // Parse URL path
        String path;
        String domain;
        try {
            URI uri = new URI(url);
            domain = uri.getHost() != null ? uri.getHost() : "unknown";
            path = uri.getPath() != null ? uri.getPath() : "/";
        } catch (Exception e) {
            domain = "unknown";
            path = url;
        }

        // Set root name to domain
        if ("Site Map".equals(root.getValue().name)) {
            root.setValue(new SiteNode(domain, url, true, 0, "dir"));
        }

        // Split path into segments
        String[] segments = path.split("/");
        TreeItem<SiteNode> current = root;
        StringBuilder pathBuilder = new StringBuilder();

        for (int i = 1; i < segments.length; i++) {
            String segment = segments[i];
            if (segment.isEmpty()) continue;
            pathBuilder.append("/").append(segment);

            boolean isLast = (i == segments.length - 1);
            boolean isDir = !isLast;

            TreeItem<SiteNode> child = findChild(current, segment);
            if (child == null) {
                SiteNode node;
                if (isDir) {
                    node = new SiteNode(segment, url, true, 0, "dir");
                } else {
                    node = new SiteNode(segment, url, false, size, type);
                }
                child = new TreeItem<>(node);
                current.getChildren().add(child);
                sortChildren(current);
            } else if (isLast) {
                // Update existing leaf with size/type info
                SiteNode existing = child.getValue();
                child.setValue(new SiteNode(existing.name, url, false, size, type));
            }
            current = child;
        }

        // If path is just "/" add index
        if (segments.length <= 1 || (segments.length == 2 && segments[1].isEmpty())) {
            String name = "index.html";
            TreeItem<SiteNode> child = findChild(current, name);
            if (child == null) {
                child = new TreeItem<>(new SiteNode(name, url, false, size, type));
                current.getChildren().add(child);
                sortChildren(current);
            }
        }

        updateStats();
        applySearchFilter();
    }

    public void setDomain(String domain) {
        root.setValue(new SiteNode(domain, "", true, 0, "dir"));
        applySearchFilter();
    }

    public void clear() {
        root.getChildren().clear();
        root.setValue(new SiteNode("Site Map", "", true, 0, "dir"));
        pageCount = 0;
        assetCount = 0;
        updateStats();
        applySearchFilter();
    }

    // --- Toolbar ---

    private HBox buildToolbar() {
        TextField searchField = new TextField();
        searchField.setPromptText("Search tree...");
        searchField.getStyleClass().add("search-field");
        searchField.setPrefWidth(200);
        searchField.textProperty().addListener((obs, oldText, newText) -> {
            searchQuery = newText == null ? "" : newText.trim().toLowerCase();
            applySearchFilter();
        });

        statsLabel = new Label("Pages: 0 | Assets: 0 | Total: 0");
        statsLabel.getStyleClass().add("text-muted");
        statsLabel.setStyle("-fx-font-size: 12px;");

        Button expandBtn = new Button("Expand all");
        expandBtn.setOnAction(e -> {
            TreeItem<SiteNode> currentRoot = tree.getRoot();
            if (currentRoot != null) {
                setExpandAll(currentRoot, true);
            }
        });

        Button collapseBtn = new Button("Collapse all");
        collapseBtn.setOnAction(e -> {
            TreeItem<SiteNode> currentRoot = tree.getRoot();
            if (currentRoot != null) {
                setExpandAll(currentRoot, false);
                currentRoot.setExpanded(true);
            }
        });

        Button exportBtn = new Button("Export");
        exportBtn.setOnAction(e -> exportTree());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox toolbar = new HBox(8, searchField, spacer, statsLabel, expandBtn, collapseBtn, exportBtn);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        return toolbar;
    }

    // --- Tree helpers ---

    private TreeItem<SiteNode> findChild(TreeItem<SiteNode> parent, String name) {
        for (TreeItem<SiteNode> child : parent.getChildren()) {
            if (child.getValue().name.equals(name)) return child;
        }
        return null;
    }

    private void sortChildren(TreeItem<SiteNode> parent) {
        parent.getChildren().sort(Comparator
                .<TreeItem<SiteNode>, Boolean>comparing(item -> !item.getValue().isDirectory)
                .thenComparing(item -> item.getValue().name.toLowerCase()));
    }

    private void setExpandAll(TreeItem<SiteNode> item, boolean expand) {
        item.setExpanded(expand);
        for (TreeItem<SiteNode> child : item.getChildren()) {
            setExpandAll(child, expand);
        }
    }

    private void updateStats() {
        int total = pageCount + assetCount;
        statsLabel.setText("Pages: " + pageCount + " | Assets: " + assetCount + " | Total: " + total);
    }

    private void applySearchFilter() {
        if (searchQuery.isBlank()) {
            tree.setRoot(root);
            root.setExpanded(true);
            return;
        }

        TreeItem<SiteNode> filteredRoot = filterNode(root, searchQuery);
        if (filteredRoot == null) {
            filteredRoot = new TreeItem<>(root.getValue());
        }
        setExpandAll(filteredRoot, true);
        tree.setRoot(filteredRoot);
    }

    private TreeItem<SiteNode> filterNode(TreeItem<SiteNode> node, String query) {
        SiteNode value = node.getValue();
        boolean selfMatch = matchesQuery(value, query);

        TreeItem<SiteNode> copy = new TreeItem<>(value);
        for (TreeItem<SiteNode> child : node.getChildren()) {
            TreeItem<SiteNode> filteredChild = filterNode(child, query);
            if (filteredChild != null) {
                copy.getChildren().add(filteredChild);
            }
        }

        if (selfMatch || !copy.getChildren().isEmpty()) {
            return copy;
        }
        return null;
    }

    private static boolean matchesQuery(SiteNode node, String query) {
        if (node == null) return false;
        if (node.name != null && node.name.toLowerCase().contains(query)) return true;
        return node.url != null && node.url.toLowerCase().contains(query);
    }

    private String guessType(String url, String contentType) {
        if (contentType != null) {
            String ct = contentType.toLowerCase();
            if (ct.contains("html")) return "html";
            if (ct.contains("css")) return "css";
            if (ct.contains("javascript") || ct.contains("ecmascript")) return "js";
            if (ct.contains("image")) return "image";
            if (ct.contains("font") || ct.contains("woff") || ct.contains("ttf")) return "font";
        }
        String lower = url.toLowerCase();
        if (lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith("/")) return "html";
        if (lower.endsWith(".css")) return "css";
        if (lower.endsWith(".js")) return "js";
        if (lower.matches(".*\\.(png|jpg|jpeg|gif|svg|webp|ico|bmp)$")) return "image";
        if (lower.matches(".*\\.(woff2?|ttf|otf|eot)$")) return "font";
        return "other";
    }

    // --- Export ---

    private void exportTree() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Site Map");
        chooser.setInitialFileName("jcrawl-sitemap.txt");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Text", "*.txt"));
        File file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) return;
        try (PrintWriter pw = new PrintWriter(file)) {
            exportNode(pw, root, 0);
        } catch (Exception ex) {
            System.err.println("Export failed: " + ex.getMessage());
        }
    }

    private void exportNode(PrintWriter pw, TreeItem<SiteNode> item, int depth) {
        String indent = "  ".repeat(depth);
        SiteNode node = item.getValue();
        String sizeStr = node.size > 0 ? " (" + formatBytes(node.size) + ")" : "";
        pw.println(indent + node.name + sizeStr);
        for (TreeItem<SiteNode> child : item.getChildren()) {
            exportNode(pw, child, depth + 1);
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }

    // --- Custom tree cell ---

    private static class SiteTreeCell extends TreeCell<SiteNode> {
        private final ContextMenu contextMenu;

        SiteTreeCell() {
            contextMenu = new ContextMenu();
            MenuItem copyUrl = new MenuItem("Copy URL");
            copyUrl.setOnAction(e -> {
                SiteNode node = getItem();
                if (node != null && node.url != null && !node.url.isEmpty()) {
                    ClipboardContent cc = new ClipboardContent();
                    cc.putString(node.url);
                    Clipboard.getSystemClipboard().setContent(cc);
                }
            });
            contextMenu.getItems().add(copyUrl);
        }

        @Override
        protected void updateItem(SiteNode item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setText(null);
                setGraphic(null);
                setContextMenu(null);
                return;
            }

            // Type icon (colored small rectangle)
            Rectangle icon = new Rectangle(10, 10);
            icon.setArcWidth(3);
            icon.setArcHeight(3);
            icon.setStyle("-fx-fill: " + typeColor(item.type) + ";");

            // Name + size
            String display = item.name;
            if (item.size > 0) {
                display += "  " + formatBytes(item.size);
            }

            Label nameLabel = new Label(display);
            nameLabel.setStyle("-fx-font-size: 12px;");
            if (item.isDirectory) {
                nameLabel.setStyle("-fx-font-size: 12px; -fx-font-weight: bold;");
                icon.setStyle("-fx-fill: #000000;");
            } else {
                nameLabel.setStyle("-fx-font-size: 12px;");
            }

            HBox box = new HBox(8, icon, nameLabel);
            box.setAlignment(Pos.CENTER_LEFT);

            setGraphic(box);
            setText(null);
            setContextMenu(contextMenu);
        }

        private static String typeColor(String type) {
            switch (type) {
                case "html":  return "#000000";
                case "css":   return "#000000";
                case "js":    return "#000000";
                case "image": return "#000000";
                case "font":  return "#000000";
                case "dir":   return "#000000";
                default:      return "#000000";
            }
        }
    }

    // --- Site node data ---

    static class SiteNode {
        final String name;
        final String url;
        final boolean isDirectory;
        final long size;
        final String type;

        SiteNode(String name, String url, boolean isDirectory, long size, String type) {
            this.name = name;
            this.url = url;
            this.isDirectory = isDirectory;
            this.size = size;
            this.type = type;
        }

        @Override
        public String toString() { return name; }
    }

}
