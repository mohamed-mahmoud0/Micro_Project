package gui;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Program entry point. Owner: Person 5.
 *
 *   java -cp out gui.Main           opens the settings window
 *   java -cp out gui.Main --demo    opens the main window on the hand-made demo snapshots
 */
public class Main {
    public static void main(String[] args) {
        // Any unexpected error is shown in a message box instead of silently killing the GUI.
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            e.printStackTrace();
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                    "Unexpected error:\n" + e, "Error", JOptionPane.ERROR_MESSAGE));
        });

        boolean demo = args.length > 0 && args[0].equals("--demo");
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // keep Swing's default look
            }
            SettingsWindow settings = new SettingsWindow();
            if (demo) {
                MainWindow.demo(() -> settings.setVisible(true)).setVisible(true);
            } else {
                settings.setVisible(true);
            }
        });
    }
}
