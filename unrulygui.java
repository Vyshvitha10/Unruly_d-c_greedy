package unruly;

import javax.swing.*;
import javax.swing.Timer;

import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;

public class unrulygui extends JFrame {

    private static final long serialVersionUID = 1L;
    private static final String EMPTY = ".";
    private static final String BLACK = "B";
    private static final String WHITE = "W";

    // rectangular board
    private int rows = 4;   
    private int cols = 4;

    private String[][] board;
    private String[][] initialBoard; // stores the starting puzzle
    private boolean[][] prefilled;

    private JComboBox<String> levelBox;
    private BoardPanel boardPanel;
    private JLabel statusLabel; // shows whose turn it is

    // custom settings & flags
    private boolean enforceUnique = true;
    private String customDifficulty = null; // null means use levelBox
    private boolean useCustomDifficulty = false;

    // --- Undo / Redo state (for user moves only) ---
    private Stack<String[][]> undoStack = new Stack<>();
    private Stack<String[][]> redoStack = new Stack<>();
    private JButton undoBtn; // promoted to field so multiple methods can access
    private JButton redoBtn;

    // --- Computer move history (so computer moves remain and are not undoable) ---
    private static class Move {
        int r, c;
        String oldVal, newVal;
        Move(int r, int c, String oldVal, String newVal) {
            this.r = r; this.c = c; this.oldVal = oldVal; this.newVal = newVal;
        }
    }
    private Stack<Move> compHistory = new Stack<>(); // one entry per user move (computer replies)

    // turn control
    private boolean computerTurn = false; // after user move this becomes true until AI plays

    // ⏱ Timer: when the current game started
    private long startTimeMillis = 0L;

    public unrulygui() {
        // removed "User vs Computer" from window title
        super("Unruly — Modern Edition");

        // --------------------------- MENU BAR --------------------------------
        JMenuBar menuBar = new JMenuBar();
        JMenu gameMenu = new JMenu("Game");
        JMenu typeMenu = new JMenu("Type");
        menuBar.add(gameMenu);
        menuBar.add(typeMenu);

        JButton newGameBtn = new JButton("New game");
        styleButton(newGameBtn);
        newGameBtn.addActionListener(e -> {
            clearUndoRedo();
            compHistory.clear();
            startGame();
        });

        JButton restartBtn = new JButton("Restart game");
        styleButton(restartBtn);
        restartBtn.addActionListener(e -> {
            if (initialBoard == null) return;
            clearUndoRedo();
            compHistory.clear();
            board = new String[rows][cols];
            prefilled = new boolean[rows][cols];
            for (int r = 0; r < rows; r++)
                System.arraycopy(initialBoard[r], 0, board[r], 0, cols);
            for (int r = 0; r < rows; r++)
                for (int c = 0; c < cols; c++)
                    prefilled[r][c] = !board[r][c].equals(EMPTY);
            computerTurn = false;
            // restart timer for this run
            startTimeMillis = System.currentTimeMillis();
            updateStatus();
            boardPanel.repaint();
        });

        // create and store undo/redo buttons as fields
        undoBtn = new JButton("Undo (user move)");
        styleButton(undoBtn);
        undoBtn.setEnabled(false); // initially disabled
        undoBtn.addActionListener(e -> {
            performUndo();
        });

        redoBtn = new JButton("Redo (user move)");
        styleButton(redoBtn);
        redoBtn.setEnabled(false); // initially disabled
        redoBtn.addActionListener(e -> {
            performRedo();
        });

        JButton solveBtn = new JButton("Solve game");
        styleButton(solveBtn);
        solveBtn.addActionListener(e -> {
            clearUndoRedo();
            compHistory.clear();
            board = generateSolvedBoard();
            prefilled = new boolean[rows][cols];
            for (int r = 0; r < rows; r++)
                for (int c = 0; c < cols; c++)
                    prefilled[r][c] = true;
            initialBoard = new String[rows][cols];
            for (int r = 0; r < rows; r++) System.arraycopy(board[r], 0, initialBoard[r], 0, cols);
            computerTurn = false;
            // solving instantly; you can still show time if you want, but here we just reset
            startTimeMillis = System.currentTimeMillis();
            updateStatus();
            boardPanel.repaint();
        });

        menuBar.add(newGameBtn);
        menuBar.add(restartBtn);
        menuBar.add(undoBtn);
        menuBar.add(redoBtn);
        menuBar.add(solveBtn);

        setJMenuBar(menuBar);

        // --------------------------- TYPE MENU ITEMS ---------------------------
        addTypeMenuItem(typeMenu, "8x8 Trivial", 8, 8);
        addTypeMenuItem(typeMenu, "8x8 Easy", 8, 8);
        addTypeMenuItem(typeMenu, "8x8 Normal", 8, 8);
        addTypeMenuItem(typeMenu, "10x10 Easy", 10, 10);
        addTypeMenuItem(typeMenu, "10x10 Normal", 10, 10);
        addTypeMenuItem(typeMenu, "14x14 Easy", 14, 14);
        addTypeMenuItem(typeMenu, "14x14 Normal", 14, 14);
        typeMenu.addSeparator();

        JMenuItem custom = new JMenuItem("Custom...");
        custom.addActionListener(e -> showCustomDialog());
        typeMenu.add(custom);

        // --------------------------- TOP PANEL --------------------------------
        JPanel top = new JPanel(new FlowLayout(FlowLayout.CENTER, 15, 10));
        top.setBackground(new Color(40, 40, 40));
        top.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        // removed "User vs Computer" from label
        JLabel title = new JLabel("Unruly Puzzle");
        title.setFont(new Font("SansSerif", Font.BOLD, 18));
        title.setForeground(Color.WHITE);
        top.add(title);

        levelBox = new JComboBox<>(new String[]{"Easy", "Medium", "Hard"});
        styleCombo(levelBox);
        levelBox.addActionListener(e -> useCustomDifficulty = false);
        top.add(levelBox);

        JButton startBtn = new JButton("Start");
        styleButton(startBtn);
        startBtn.addActionListener(e -> {
            clearUndoRedo();
            compHistory.clear();
            startGame();
        });
        top.add(startBtn);

        // status label
        statusLabel = new JLabel(" ");
        statusLabel.setForeground(Color.WHITE);
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 14));
        top.add(statusLabel);

        add(top, BorderLayout.NORTH);

        // --------------------------- GRID PANEL ------------------------------
        boardPanel = new BoardPanel();
        add(boardPanel, BorderLayout.CENTER);

        setSize(750, 780);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setVisible(true);

        startGame();
    }

    private void addTypeMenuItem(JMenu menu, String label, int r, int c) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> {
            rows = r;
            cols = c;
            useCustomDifficulty = false;
            clearUndoRedo();
            compHistory.clear();
            startGame();
        });
        menu.add(item);
    }

    private void showCustomDialog() {
        JTextField widthField = new JTextField(Integer.toString(cols), 6);
        JTextField heightField = new JTextField(Integer.toString(rows), 6);
        JCheckBox uniqueCheck = new JCheckBox("Unique rows and columns", enforceUnique);
        JComboBox<String> diffBox = new JComboBox<>(new String[]{"Trivial", "Easy", "Normal"});

        if (customDifficulty != null) diffBox.setSelectedItem(customDifficulty);

        JPanel panel = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(6, 6, 6, 6);

        gbc.gridx = 0; gbc.gridy = 0;
        panel.add(new JLabel("Width (columns)"), gbc);
        gbc.gridx = 1;
        panel.add(widthField, gbc);

        gbc.gridx = 0; gbc.gridy = 1;
        panel.add(new JLabel("Height (rows)"), gbc);
        gbc.gridx = 1;
        panel.add(heightField, gbc);

        gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 2;
        panel.add(uniqueCheck, gbc);

        gbc.gridx = 0; gbc.gridy = 3; gbc.gridwidth = 1;
        panel.add(new JLabel("Difficulty"), gbc);
        gbc.gridx = 1;
        panel.add(diffBox, gbc);

        int result = JOptionPane.showConfirmDialog(this, panel, "Unruly configuration", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) return;

        try {
            int w = Integer.parseInt(widthField.getText().trim());
            int h = Integer.parseInt(heightField.getText().trim());

            if (w < 4 || h < 4 || w > 40 || h > 40) {
                JOptionPane.showMessageDialog(this, "Width/height must be between 4 and 40.", "Invalid size", JOptionPane.ERROR_MESSAGE);
                return;
            }
            if ((w % 2 != 0) || (h % 2 != 0)) {
                int ans = JOptionPane.showConfirmDialog(this, "Odd sizes may produce unsolvable puzzles. Continue anyway?", "Odd size", JOptionPane.YES_NO_OPTION);
                if (ans != JOptionPane.YES_OPTION) return;
            }

            cols = w;
            rows = h;
            enforceUnique = uniqueCheck.isSelected();
            customDifficulty = (String) diffBox.getSelectedItem();
            useCustomDifficulty = true;

            clearUndoRedo();
            compHistory.clear();
            startGame();
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Invalid integer for width/height.", "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void styleCombo(JComboBox<String> box) {
        box.setFont(new Font("SansSerif", Font.PLAIN, 16));
        box.setBackground(new Color(60, 60, 60));
        box.setForeground(Color.WHITE);
    }

    private void styleButton(JButton btn) {
        btn.setFont(new Font("SansSerif", Font.BOLD, 16));
        btn.setBackground(new Color(70, 130, 180));
        btn.setForeground(Color.WHITE);
        btn.setFocusPainted(false);
        btn.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
    }

    private void startGame() {
        board = new String[rows][cols];
        prefilled = new boolean[rows][cols];
        initialBoard = new String[rows][cols];

        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                board[r][c] = EMPTY;

        String[][] solved = generateSolvedBoard();

        String diff = useCustomDifficulty && customDifficulty != null ? customDifficulty : (String) levelBox.getSelectedItem();

        double ratio = switch (diff) {
            case "Trivial" -> 0.55;
            case "Easy" -> 0.45;
            case "Normal", "Medium" -> 0.35;
            default -> 0.25;
        };

        int total = rows * cols;
        int keep = (int) (total * ratio);
        Random rand = new Random();

        for (int r = 0; r < rows; r++) {
            System.arraycopy(solved[r], 0, board[r], 0, cols);
            for (int c = 0; c < cols; c++)
                prefilled[r][c] = true;
        }

        int remove = total - keep;
        while (remove > 0) {
            int r = rand.nextInt(rows);
            int c = rand.nextInt(cols);
            if (!board[r][c].equals(EMPTY)) {
                board[r][c] = EMPTY;
                prefilled[r][c] = false;
                remove--;
            }
        }

        for (int r = 0; r < rows; r++)
            System.arraycopy(board[r], 0, initialBoard[r], 0, cols);

        computerTurn = false;
        // start timer for this new puzzle
        startTimeMillis = System.currentTimeMillis();
        updateStatus();
        boardPanel.repaint();
    }

    // ======================= SOLVER & VALIDATION ========================
    private String[][] generateSolvedBoard() {
        String[][] solved = new String[rows][cols];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                solved[r][c] = EMPTY;

        long base = 300L;
        long maxTimeMillis = Math.min(10_000L, Math.max(1_000L, base * rows * cols));
        long startTime = System.currentTimeMillis();

        boolean solvedOk = solveCell(solved, 0, startTime, maxTimeMillis);
        if (solvedOk) return solved;

        return generateHeuristicBoard();
    }

    private boolean solveCell(String[][] grid, int pos, long startTime, long maxTimeMillis) {
        if (System.currentTimeMillis() - startTime > maxTimeMillis) return false;
        if (pos == rows * cols) {
            for (int r = 0; r < rows; r++) if (!isValidRow(grid[r])) return false;
            for (int c = 0; c < cols; c++) if (!isValidColumn(grid, c)) return false;
            if (enforceUnique) {
                if (!uniqueRows(grid)) return false;
                if (!uniqueCols(grid)) return false;
            }
            return true;
        }
        int r = pos / cols, c = pos % cols;
        for (String color : new String[]{BLACK, WHITE}) {
            if (isValidPlace(grid, r, c, color)) {
                grid[r][c] = color;
                if (solveCell(grid, pos + 1, startTime, maxTimeMillis)) return true;
                grid[r][c] = EMPTY;
            }
        }
        return false;
    }

    private String[][] generateHeuristicBoard() {
        Random rand = new Random();
        int attempts = Math.max(200, rows * cols * 20);
        for (int a = 0; a < attempts; a++) {
            String[][] g = new String[rows][cols];
            for (int rr = 0; rr < rows; rr++)
                for (int cc = 0; cc < cols; cc++)
                    g[rr][cc] = EMPTY;
            boolean failed = false;
            for (int r = 0; r < rows && !failed; r++) {
                for (int c = 0; c < cols; c++) {
                    String[] order = rand.nextBoolean() ? new String[]{BLACK, WHITE} : new String[]{WHITE, BLACK};
                    boolean placed = false;
                    for (String color : order) {
                        if (isValidPlaceHeuristic(g, r, c, color)) {
                            g[r][c] = color;
                            placed = true;
                            break;
                        }
                    }
                    if (!placed) { failed = true; break; }
                }
            }
            if (!failed) {
                boolean ok = true;
                for (int r = 0; r < rows && ok; r++) if (!isValidRow(g[r])) ok = false;
                for (int c = 0; c < cols && ok; c++) if (!isValidColumn(g, c)) ok = false;
                if (ok && enforceUnique) {
                    if (!uniqueRows(g) || !uniqueCols(g)) ok = false;
                }
                if (ok) return g;
            }
        }
        String[][] fallback = new String[rows][cols];
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                fallback[r][c] = (r + c) % 2 == 0 ? BLACK : WHITE;
        return fallback;
    }

    private boolean isValidPlaceHeuristic(String[][] grid, int r, int c, String color) {
        grid[r][c] = color;
        for (int i = Math.max(0, c - 2); i <= c; i++)
            if (i + 2 < cols && !grid[r][i].equals(EMPTY) && grid[r][i].equals(grid[r][i + 1]) && grid[r][i].equals(grid[r][i + 2])) {
                grid[r][c] = EMPTY; return false;
            }
        for (int i = Math.max(0, r - 2); i <= r; i++)
            if (i + 2 < rows && !grid[i][c].equals(EMPTY) && grid[i][c].equals(grid[i + 1][c]) && grid[i][c].equals(grid[i + 2][c])) {
                grid[r][c] = EMPTY; return false;
            }
        boolean rowFull = true; int b = 0, w = 0;
        for (int cc = 0; cc < cols; cc++) {
            if (grid[r][cc].equals(EMPTY)) rowFull = false;
            if (grid[r][cc].equals(BLACK)) b++; else if (grid[r][cc].equals(WHITE)) w++;
        }
        if (rowFull && cols % 2 == 0 && b != w) { grid[r][c] = EMPTY; return false; }
        boolean colFull = true; b = 0; w = 0;
        for (int rr = 0; rr < rows; rr++) {
            if (grid[rr][c].equals(EMPTY)) colFull = false;
            if (grid[rr][c].equals(BLACK)) b++; else if (grid[rr][c].equals(WHITE)) w++;
        }
        if (colFull && rows % 2 == 0 && b != w) { grid[r][c] = EMPTY; return false; }
        grid[r][c] = EMPTY; return true;
    }

    private boolean isValidPlace(String[][] grid, int r, int c, String color) {
        String old = grid[r][c];
        grid[r][c] = color;
        boolean ok = isValidRow(grid[r]) && isValidColumn(grid, c);
        if (enforceUnique) ok = ok && uniqueRows(grid) && uniqueCols(grid);
        grid[r][c] = old;
        return ok;
    }

    private boolean isValidRow(String[] row) {
        // Rule 1: No three consecutive same colors
        for (int i = 0; i < row.length - 2; i++) {
            if (!row[i].equals(EMPTY) &&
                row[i].equals(row[i + 1]) &&
                row[i].equals(row[i + 2])) {
                return false;
            }
        }

        int black = 0, white = 0, empty = 0;

        for (String s : row) {
            if (s.equals(BLACK)) black++;
            else if (s.equals(WHITE)) white++;
            else empty++;
        }

        int half = row.length / 2;

        // Never allow exceeding half
        if (black > half || white > half) {
            return false;
        }

        // When full → must be equal
        if (empty == 0 && black != white) {
            return false;
        }

        return true;
    }


    private boolean isValidColumn(String[][] grid, int c) {
        String[] col = new String[rows];
        for (int r = 0; r < rows; r++) col[r] = grid[r][c];
        return isValidRow(col);
    }

    private boolean uniqueRows(String[][] grid) {
        HashSet<String> set = new HashSet<>();
        for (int r = 0; r < rows; r++) {
            boolean full = true;
            for (int c = 0; c < cols; c++) if (grid[r][c].equals(EMPTY)) full = false;
            if (full) {
                StringBuilder sb = new StringBuilder();
                for (int c = 0; c < cols; c++) sb.append(grid[r][c]);
                if (!set.add(sb.toString())) return false;
            }
        }
        return true;
    }

    private boolean uniqueCols(String[][] grid) {
        HashSet<String> set = new HashSet<>();
        for (int c = 0; c < cols; c++) {
            boolean full = true; StringBuilder sb = new StringBuilder();
            for (int r = 0; r < rows; r++) {
                if (grid[r][c].equals(EMPTY)) full = false;
                sb.append(grid[r][c]);
            }
            if (full && !set.add(sb.toString())) return false;
        }
        return true;
    }

    private boolean isBoardSolved() {
        // check all rows and columns
        for (int r = 0; r < rows; r++)
            if (!isValidRow(board[r])) return false;
        for (int c = 0; c < cols; c++)
            if (!isValidColumn(board, c)) return false;

        // check uniqueness if enforced
        if (enforceUnique) {
            if (!uniqueRows(board) || !uniqueCols(board)) return false;
        }

        // check if all cells are filled
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++)
                if (board[r][c].equals(EMPTY)) return false;

        return true;
    }

    // check if board is valid so far (no rules broken), even if incomplete
    private boolean isBoardConsistent() {
        // rows & columns obey local rules
        for (int r = 0; r < rows; r++)
            if (!isValidRow(board[r])) return false;
        for (int c = 0; c < cols; c++)
            if (!isValidColumn(board, c)) return false;

        // uniqueness only for fully filled rows/columns (same as uniqueRows/uniqueCols)
        if (enforceUnique) {
            if (!uniqueRows(board) || !uniqueCols(board)) return false;
        }

        return true;
    }

    // for the computer – simulate the move and make sure board stays consistent
    private boolean isSafeComputerMove(int r, int c, String color) {
        String old = board[r][c];
        board[r][c] = color;
        boolean ok = isBoardConsistent();
        board[r][c] = old;
        return ok;
    }

    // ⏱ format elapsed time since startTimeMillis
    private String getElapsedTimeText() {
        if (startTimeMillis == 0L) return "Time: 0:00";
        long elapsedMs = System.currentTimeMillis() - startTimeMillis;
        long totalSeconds = elapsedMs / 1000;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return String.format("Time: %d:%02d", minutes, seconds);
    }

    // --------------------------- BOARD PANEL ------------------------------
    private class BoardPanel extends JPanel {
        public BoardPanel() {
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    // only accept user clicks when it's user's turn
                    if (computerTurn) return;

                    int tileW = Math.max(1, getWidth() / cols);
                    int tileH = Math.max(1, getHeight() / rows);
                    int c = Math.min(cols - 1, e.getX() / tileW);
                    int r = Math.min(rows - 1, e.getY() / tileH);

                    if (r < 0 || c < 0 || r >= rows || c >= cols) return;
                    if (prefilled[r][c]) return; // cannot change prefilled squares

                    // SAVE current board state before any user modification (user undo)
                    saveCurrentStateForUndo();

                    // apply user move based on click count
                    if (e.getClickCount() == 1) {
                        // Single click: cycle through EMPTY -> BLACK -> WHITE -> EMPTY
                        switch (board[r][c]) {
                            case EMPTY -> board[r][c] = BLACK;
                            case BLACK -> board[r][c] = WHITE;
                            case WHITE -> board[r][c] = EMPTY;
                        }
                    } else if (e.getClickCount() == 2) {
                        // Double click: set to EMPTY (clear the cell)
                        board[r][c] = EMPTY;
                    }

                    boardPanel.repaint();

                    // Check if board is still consistent after user move
                    if (!isBoardConsistent()) {
                        computerTurn = false;
                        updateStatus();
                        // Board is invalid - user must correct it
                        return;
                    }

                    // After user move, check if puzzle is solved
                    if (isBoardSolved()) {
                        computerTurn = false;
                        updateStatus();
                        JOptionPane.showMessageDialog(
                                unrulygui.this,
                                "Congratulations! Puzzle solved!\n" + getElapsedTimeText(),
                                "Solved",
                                JOptionPane.INFORMATION_MESSAGE
                        );
                        return;
                    }

                    // Valid user move - now it's computer's turn
                    computerTurn = true;
                    updateStatus();

                    // Use Swing Timer for a small visual delay (400ms) before computer moves
                    Timer timer = new Timer(400, ev -> {
                        ((Timer) ev.getSource()).stop();
                        computerPlayMove();
                    });
                    timer.setRepeats(false);
                    timer.start();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            int w = getWidth(), h = getHeight();
            int tileW = Math.max(1, w / cols), tileH = Math.max(1, h / rows);

            Graphics2D g2 = (Graphics2D) g;
            g2.setStroke(new BasicStroke(3)); // thicker borders

            // Precompute row and column counts for imbalance check
            int[] blackRows = new int[rows], whiteRows = new int[rows];
            int[] blackCols = new int[cols], whiteCols = new int[cols];

            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    if (board[r][c].equals(BLACK)) blackRows[r]++;
                    else if (board[r][c].equals(WHITE)) whiteRows[r]++;
                }
            }
            for (int c = 0; c < cols; c++) {
                for (int r = 0; r < rows; r++) {
                    if (board[r][c].equals(BLACK)) blackCols[c]++;
                    else if (board[r][c].equals(WHITE)) whiteCols[c]++;
                }
            }

            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    // Draw cell background
                    g2.setColor(Color.LIGHT_GRAY);
                    g2.fillRect(c * tileW, r * tileH, tileW, tileH);

                    // Draw cell content
                    if (!board[r][c].equals(EMPTY)) {
                        g2.setColor(board[r][c].equals(BLACK) ? Color.BLACK : Color.WHITE);
                        g2.fillRect(c * tileW + 2, r * tileH + 2, tileW - 3, tileH - 3);
                    }

                    // highlight invalid cells in red (3-in-a-row violation or row/col imbalance)
                    boolean invalid = !board[r][c].equals(EMPTY) && !isValidPlace(board, r, c, board[r][c]);
                    g2.setColor(invalid ? Color.RED : Color.GRAY);
                    g2.drawRect(c * tileW, r * tileH, tileW, tileH);

                    // show exclamation mark if row or column is unbalanced
                    boolean rowUnbalanced = (blackRows[r] + whiteRows[r] == cols) && blackRows[r] != whiteRows[r];
                    boolean colUnbalanced = (blackCols[c] + whiteCols[c] == rows) && blackCols[c] != whiteCols[c];

                    if (rowUnbalanced || colUnbalanced) {
                        g2.setColor(Color.RED);
                        g2.setFont(new Font("SansSerif", Font.BOLD, Math.max(10, tileH / 5)));
                        g2.drawString("!", c * tileW + tileW / 2 - 3, r * tileH + tileH / 2 + 3);
                    }
                    
                    // Draw prefilled cell indicator (dashed border)
                    if (prefilled[r][c]) {
                        Stroke oldStroke = g2.getStroke();
                        float[] dash = {3f, 3f};
                        g2.setStroke(new BasicStroke(
                                1.2f,
                                BasicStroke.CAP_BUTT,
                                BasicStroke.JOIN_MITER,
                                10f,
                                dash,
                                0f
                        ));
                        g2.setColor(Color.GRAY);
                        g2.drawRect(
                                c * tileW + 5,
                                r * tileH + 5,
                                tileW - 10,
                                tileH - 10
                        );
                        g2.setStroke(oldStroke);
                    }
                }
            }
        }
    }

    // --- helper to save & manage state for undo/redo (user moves only) ---
    private void saveCurrentStateForUndo() {
        // push deep copy of current board
        undoStack.push(deepCopy(board));
        undoBtn.setEnabled(true);
        // clear redo because new action invalidates redo history
        redoStack.clear();
        redoBtn.setEnabled(false);
    }

    private void performUndo() {
        if (undoStack.isEmpty()) return;

        // Save current full state for redo
        redoStack.push(deepCopy(board));
        redoBtn.setEnabled(true);

        // Undo user move
        String[][] prev = undoStack.pop();
        board = deepCopy(prev);

        // Reapply computer move
        if (!compHistory.isEmpty()) {
            Move cm = compHistory.peek(); // IMPORTANT: peek, not pop
            board[cm.r][cm.c] = cm.newVal;
        }

        if (undoStack.isEmpty()) undoBtn.setEnabled(false);

        computerTurn = false;
        updateStatus();
        boardPanel.repaint();
    }


    private void performRedo() {
        if (redoStack.isEmpty()) return;

        // Save current state for undo
        undoStack.push(deepCopy(board));
        undoBtn.setEnabled(true);

        // Restore redo state
        board = deepCopy(redoStack.pop());

        if (redoStack.isEmpty()) redoBtn.setEnabled(false);

        computerTurn = false;
        updateStatus();
        boardPanel.repaint();
    }


    private void clearUndoRedo() {
        undoStack.clear();
        redoStack.clear();
        if (undoBtn != null) undoBtn.setEnabled(false);
        if (redoBtn != null) redoBtn.setEnabled(false);
    }

    private String[][] deepCopy(String[][] src) {
        String[][] copy = new String[src.length][src[0].length];
        for (int r = 0; r < src.length; r++)
            System.arraycopy(src[r], 0, copy[r], 0, src[0].length);
        return copy;
    }

    private void updateStatus() {
        if (isBoardSolved()) {
            statusLabel.setText("Solved! " + getElapsedTimeText());
            return;
        }
        if (computerTurn) statusLabel.setText("Computer thinking...");
        else statusLabel.setText("Your move");
    }

    // ====================== NEW DIVIDE & CONQUER AI ======================
    
    /**
     * Represents a quadrant region of the board
     */
    private class Quadrant {
        int r1, r2, c1, c2;  // inclusive bounds
        int emptyCount;
        int priority;  // 1-4 (1 highest priority)
        
        Quadrant(int r1, int r2, int c1, int c2, int priority) {
            this.r1 = r1;
            this.r2 = r2;
            this.c1 = c1;
            this.c2 = c2;
            this.priority = priority;
            this.emptyCount = countEmptyInRegion(r1, r2, c1, c2);
        }
        
        boolean isValid() {
            return r1 <= r2 && c1 <= c2 && r1 >= 0 && r2 < rows && c1 >= 0 && c2 < cols;
        }
        
        int getWidth() { return c2 - c1 + 1; }
        int getHeight() { return r2 - r1 + 1; }
        int getSize() { return getWidth() * getHeight(); }
    }

    /**
     * Count empty cells in a region using divide and conquer
     */
    private int countEmptyInRegion(int r1, int r2, int c1, int c2) {
        // Handle invalid ranges
        if (r1 > r2 || c1 > c2 || r1 < 0 || r2 >= rows || c1 < 0 || c2 >= cols) {
            return 0;
        }

        // Base case: single cell
        if (r1 == r2 && c1 == c2) {
            return (board[r1][c1].equals(EMPTY) && !prefilled[r1][c1]) ? 1 : 0;
        }

        int midRow = (r1 + r2) / 2;
        int midCol = (c1 + c2) / 2;

        int count = 0;

        // Top-left quadrant
        count += countEmptyInRegion(r1, midRow, c1, midCol);
        
        // Top-right quadrant (if exists)
        if (midCol + 1 <= c2) {
            count += countEmptyInRegion(r1, midRow, midCol + 1, c2);
        }
        
        // Bottom-left quadrant (if exists)
        if (midRow + 1 <= r2) {
            count += countEmptyInRegion(midRow + 1, r2, c1, midCol);
        }
        
        // Bottom-right quadrant (if exists)
        if (midRow + 1 <= r2 && midCol + 1 <= c2) {
            count += countEmptyInRegion(midRow + 1, r2, midCol + 1, c2);
        }

        return count;
    }

    /**
     * Get all quadrants of a given region
     */
    private List<Quadrant> getQuadrants(Quadrant region) {
        List<Quadrant> quadrants = new ArrayList<>();
        
        int midRow = (region.r1 + region.r2) / 2;
        int midCol = (region.c1 + region.c2) / 2;
        
        // Add quadrants in priority order (top-left, top-right, bottom-left, bottom-right)
        // Priority 1-4
        quadrants.add(new Quadrant(region.r1, midRow, region.c1, midCol, 1));  // top-left
        quadrants.add(new Quadrant(region.r1, midRow, midCol + 1, region.c2, 2));  // top-right
        quadrants.add(new Quadrant(midRow + 1, region.r2, region.c1, midCol, 3));  // bottom-left
        quadrants.add(new Quadrant(midRow + 1, region.r2, midCol + 1, region.c2, 4));  // bottom-right
        
        // Filter out invalid quadrants (when region dimensions are odd)
        quadrants.removeIf(q -> !q.isValid());
        
        return quadrants;
    }

    /**
     * Greedy quadrant selection - choose the quadrant with fewest empty cells
     */
    private Quadrant chooseBestQuadrant(List<Quadrant> quadrants) {
        if (quadrants.isEmpty()) return null;
        
        // Sort by empty count ascending (greedy: choose most constrained quadrant)
        Collections.sort(quadrants, (q1, q2) -> Integer.compare(q1.emptyCount, q2.emptyCount));
        
        // Group quadrants with same empty count
        List<Quadrant> bestQuadrants = new ArrayList<>();
        int minEmpty = quadrants.get(0).emptyCount;
        
        for (Quadrant q : quadrants) {
            if (q.emptyCount == minEmpty) {
                bestQuadrants.add(q);
            } else {
                break;
            }
        }
        
        // If multiple quadrants have same empty count, choose one with highest priority
        if (bestQuadrants.size() > 1) {
            Collections.sort(bestQuadrants, (q1, q2) -> Integer.compare(q1.priority, q2.priority));
        }
        
        return bestQuadrants.get(0);
    }

    /**
     * Find the best move by recursively dividing into quadrants
     */
    private int[] findBestMoveWithDivideConquer() {
        // Start with the entire board as the initial region
        Quadrant wholeBoard = new Quadrant(0, rows - 1, 0, cols - 1, 1);
        
        // Recursively find the best cell
        return findBestCellInRegion(wholeBoard);
    }
    
    /**
     * Recursive divide and conquer: find the best empty cell in a region
     * Returns {row, col} or null if no empty cells
     */
    private int[] findBestCellInRegion(Quadrant region) {
        // Base case: region is a single cell
        if (region.getWidth() == 1 && region.getHeight() == 1) {
            int r = region.r1;
            int c = region.c1;
            if (board[r][c].equals(EMPTY) && !prefilled[r][c]) {
                return new int[]{r, c};
            }
            return null;
        }
        
        // Divide region into quadrants
        List<Quadrant> quadrants = getQuadrants(region);
        
        // Filter out quadrants with no empty cells
        quadrants.removeIf(q -> q.emptyCount == 0);
        
        if (quadrants.isEmpty()) {
            return null;
        }
        
        // Greedy: choose the best quadrant (most constrained)
        Quadrant bestQuadrant = chooseBestQuadrant(quadrants);
        
        // Recursively find the best cell in the chosen quadrant
        return findBestCellInRegion(bestQuadrant);
    }

    /**
     * Choose the best color for a cell using greedy heuristic
     */
    private String chooseBestColorForCell(int r, int c) {
        List<String> validColors = new ArrayList<>();
        
        if (isValidPlace(board, r, c, BLACK) && isSafeComputerMove(r, c, BLACK)) {
            validColors.add(BLACK);
        }
        if (isValidPlace(board, r, c, WHITE) && isSafeComputerMove(r, c, WHITE)) {
            validColors.add(WHITE);
        }
        
        if (validColors.isEmpty()) {
            // Fallback to any valid move
            int[] fallbackMove = fallbackFindAnyMove();
            if (fallbackMove != null) {
                r = fallbackMove[0];
                c = fallbackMove[1];
                // Re-check valid colors for this new cell
                return chooseBestColorForCell(r, c);
            }
            return null;
        }
        
        if (validColors.size() == 1) {
            return validColors.get(0);
        }
        
        // Both colors are valid - use greedy heuristic to choose the better one
        String color1 = validColors.get(0);
        String color2 = validColors.get(1);
        
        int score1 = calculateCellScore(r, c, color1);
        int score2 = calculateCellScore(r, c, color2);
        
        if (score1 < score2) return color1;
        if (score2 < score1) return color2;
        
        // If scores are equal, pick randomly
        return validColors.get(new Random().nextInt(validColors.size()));
    }

    /**
     * Calculate a score for placing a color at a cell (lower is better)
     */
    private int calculateCellScore(int r, int c, String color) {
        int score = 0;
        
        // Factor 1: Row and column imbalance
        int imbalance = imbalanceAfter(r, c, color);
        score += imbalance * 10; // Weight imbalance heavily
        
        // Factor 2: Check if this move creates 3-in-a-row for the opposite color
        // (We want to avoid giving the opponent opportunities)
        score += checkAdjacentThreats(r, c, color) * 5;
        
        // Factor 3: Prefer moves that balance the quadrant
        int quadrantBalance = getQuadrantBalanceAfter(r, c, color);
        score -= quadrantBalance; // Negative because better balance is good
        
        return score;
    }

    /**
     * Check if placing this color creates threats for the opposite color
     */
    private int checkAdjacentThreats(int r, int c, String color) {
        String opposite = color.equals(BLACK) ? WHITE : BLACK;
        int threats = 0;
        
        // Check horizontal threats
        for (int dc = -2; dc <= 0; dc++) {
            int c1 = c + dc;
            int c2 = c + dc + 1;
            int c3 = c + dc + 2;
            
            if (c1 >= 0 && c2 >= 0 && c3 < cols) {
                int countOpposite = 0;
                if (c1 == c && color.equals(opposite)) countOpposite++;
                else if (c1 != c && board[r][c1].equals(opposite)) countOpposite++;
                
                if (c2 == c && color.equals(opposite)) countOpposite++;
                else if (c2 != c && board[r][c2].equals(opposite)) countOpposite++;
                
                if (c3 == c && color.equals(opposite)) countOpposite++;
                else if (c3 != c && board[r][c3].equals(opposite)) countOpposite++;
                
                if (countOpposite == 2) threats++;
            }
        }
        
        // Check vertical threats
        for (int dr = -2; dr <= 0; dr++) {
            int r1 = r + dr;
            int r2 = r + dr + 1;
            int r3 = r + dr + 2;
            
            if (r1 >= 0 && r2 >= 0 && r3 < rows) {
                int countOpposite = 0;
                if (r1 == r && color.equals(opposite)) countOpposite++;
                else if (r1 != r && board[r1][c].equals(opposite)) countOpposite++;
                
                if (r2 == r && color.equals(opposite)) countOpposite++;
                else if (r2 != r && board[r2][c].equals(opposite)) countOpposite++;
                
                if (r3 == r && color.equals(opposite)) countOpposite++;
                else if (r3 != r && board[r3][c].equals(opposite)) countOpposite++;
                
                if (countOpposite == 2) threats++;
            }
        }
        
        return threats;
    }

    /**
     * Calculate how balanced the quadrant would be after this move
     */
    private int getQuadrantBalanceAfter(int r, int c, String color) {
        // Determine which quadrant this cell belongs to
        int midRow = rows / 2;
        int midCol = cols / 2;
        
        int blackInQuadrant = 0;
        int whiteInQuadrant = 0;
        int r1, r2, c1, c2;
        
        if (r < midRow && c < midCol) {
            r1 = 0; r2 = midRow - 1; c1 = 0; c2 = midCol - 1;
        } else if (r < midRow && c >= midCol) {
            r1 = 0; r2 = midRow - 1; c1 = midCol; c2 = cols - 1;
        } else if (r >= midRow && c < midCol) {
            r1 = midRow; r2 = rows - 1; c1 = 0; c2 = midCol - 1;
        } else {
            r1 = midRow; r2 = rows - 1; c1 = midCol; c2 = cols - 1;
        }
        
        // Count colors in the quadrant (including the new move)
        for (int rr = r1; rr <= r2; rr++) {
            for (int cc = c1; cc <= c2; cc++) {
                if (rr == r && cc == c) {
                    if (color.equals(BLACK)) blackInQuadrant++;
                    else whiteInQuadrant++;
                } else {
                    if (board[rr][cc].equals(BLACK)) blackInQuadrant++;
                    else if (board[rr][cc].equals(WHITE)) whiteInQuadrant++;
                }
            }
        }
        
        // Return negative of imbalance (so better balance gives lower score)
        return -Math.abs(blackInQuadrant - whiteInQuadrant);
    }

    /**
     * imbalance heuristic: after placing color at (r,c) compute sum of absolute differences for that row and column
     */
    private int imbalanceAfter(int r, int c, String color) {
        int bRow = 0, wRow = 0;
        int bCol = 0, wCol = 0;
        for (int cc = 0; cc < cols; cc++) {
            String s = (cc == c) ? color : board[r][cc];
            if (s.equals(BLACK)) bRow++;
            else if (s.equals(WHITE)) wRow++;
        }
        for (int rr = 0; rr < rows; rr++) {
            String s = (rr == r) ? color : board[rr][c];
            if (s.equals(BLACK)) bCol++;
            else if (s.equals(WHITE)) wCol++;
        }
        int score = Math.abs(bRow - wRow) + Math.abs(bCol - wCol);
        return score;
    }

    /**
     * Fallback: find any valid empty cell (brute force)
     */
    private int[] fallbackFindAnyMove() {
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (board[r][c].equals(EMPTY) && !prefilled[r][c]) {
                    if (isValidPlace(board, r, c, BLACK) || isValidPlace(board, r, c, WHITE)) {
                        return new int[]{r, c};
                    }
                }
            }
        }
        return null;
    }

    /**
     * Main computer move function using the new divide & conquer approach
     */
    private void computerPlayMove() {
        // If somehow the board became invalid, don't move
        if (!isBoardConsistent()) {
            computerTurn = false;
            updateStatus();
            return;
        }

        // Find best move using divide and conquer
        int[] bestCell = findBestMoveWithDivideConquer();
        
        if (bestCell == null) {
            // No valid moves found with D&C, try fallback
            bestCell = fallbackFindAnyMove();
            
            if (bestCell == null) {
                computerTurn = false;
                updateStatus();
                if (isBoardSolved()) {
                    JOptionPane.showMessageDialog(
                            this,
                            "Computer completed the puzzle! (Solved)\n" + getElapsedTimeText(),
                            "Solved",
                            JOptionPane.INFORMATION_MESSAGE
                    );
                }
                return;
            }
        }

        int r = bestCell[0];
        int c = bestCell[1];
        
        // Choose the best color for this cell
        String chosenColor = chooseBestColorForCell(r, c);
        
        if (chosenColor == null) {
            // No valid color, try fallback
            String fallbackColor = fallbackPickColor();
            if (fallbackColor == null) {
                computerTurn = false;
                return;
            }
            chosenColor = fallbackColor;
        }

        // Apply computer move
        String old = board[r][c];
        board[r][c] = chosenColor;
        compHistory.push(new Move(r, c, old, chosenColor));
        
        computerTurn = false;
        updateStatus();
        boardPanel.repaint();

        // Check if solved after computer move
        if (isBoardSolved()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Computer completed the puzzle! (Solved)\n" + getElapsedTimeText(),
                    "Solved",
                    JOptionPane.INFORMATION_MESSAGE
            );
        }
    }

    /**
     * Fallback: try every empty cell and color, pick first safe valid
     */
    private String fallbackPickColor() {
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (!board[r][c].equals(EMPTY) || prefilled[r][c]) continue;
                if (isValidPlace(board, r, c, BLACK) && isSafeComputerMove(r, c, BLACK)) {
                    return BLACK;
                }
                if (isValidPlace(board, r, c, WHITE) && isSafeComputerMove(r, c, WHITE)) {
                    return WHITE;
                }
            }
        }
        return null; // no safe moves
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(unrulygui::new);
    }
}