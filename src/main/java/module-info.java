module com.flynnxchh.scrcpygui {
    requires javafx.controls;
    requires javafx.fxml;
    requires atlantafx.base;
    requires java.desktop;
    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.ikonli.material2;

    // JavaFX must be able to instantiate App, and FXML must reflect into controllers.
    exports com.flynnxchh.scrcpygui;
    opens com.flynnxchh.scrcpygui.ui to javafx.fxml;
}
