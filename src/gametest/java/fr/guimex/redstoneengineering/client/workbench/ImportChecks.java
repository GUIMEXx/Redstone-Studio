package fr.guimex.redstoneengineering.client.workbench;

public final class ImportChecks {
    public static void incompatibleTheme() {
        var panel=new Panel(Workbench.Page.SETTINGS,1);
        String old=Workbench.book.get("theme","");
        panel.applyStyle("RE2-L-125-003344");
        if (!old.equals(Workbench.book.get("theme",""))) throw new AssertionError("thème incompatible");
    }
}
