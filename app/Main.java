/*
 * Main class for the Connect Messaging App.
 * This class extends the JavaFX Application class
 */

import database.Database;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class Main extends Application { 
    // The scene remains active so its root can switch between login and chat views.
    private Scene scene;

    // Create the primary window, load styles, and show the login screen.
    @Override
    public void start(Stage stage) {

        Database.initializeDatabase();
        
        scene = new Scene(new LoginScreen(this::trySignIn), 1000, 660);
        scene.getStylesheets().addAll( //adds the style resources into the project
            getClass().getResource("/Styles/RootStyles.css").toExternalForm(),
            getClass().getResource("/Styles/LogInStyles.css").toExternalForm(),
            getClass().getResource("/Styles/ChatStyles.css").toExternalForm()
        );

        stage.setTitle("TalkativePigeon - Messaging App");
        stage.setMinWidth(800);
        stage.setMinHeight(520);
        stage.setScene(scene);
        stage.show();
}
    // Replace the login view with the main chat view.
    private void showChatScreen() {
        scene.setRoot(new ChatScreen());
    }
        // Verify credentials, remember the signed-in user, and open the chat view.
        private boolean trySignIn(String username, char[] password) {
            int userId = security.LoginService.signIn(username, password);
            if (userId < 0) return false;
            ConversationData.setCurrentUserId(userId);
            showChatScreen();
            return true;
        }
    // Standard Java entry point that hands startup control to JavaFX.
    public static void main(String[] args) {
        launch(args); 
    }
}
