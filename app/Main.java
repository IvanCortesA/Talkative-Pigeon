/*
 * Main class for the Connect Messaging App.
 * This class extends the JavaFX Application class
 */

import database.Database;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class Main extends Application { 
    private Scene scene;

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
    private void showChatScreen() {
        scene.setRoot(new ChatScreen());
    }
        private boolean trySignIn(String username, char[] password) {
            int userId = security.LoginService.signIn(username, password);
            if (userId < 0) return false;
            ConversationData.setCurrentUserId(userId);
            showChatScreen();
            return true;
        }
    public static void main(String[] args) {
        launch(args); 
    }
}
