package fr.guimex.redstoneengineering.client.lab;

import fr.guimex.redstoneengineering.lab.Assembler;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

final class RomPaddingTest {
    @Test void distinguishPaddingFromTargetWordAndUnfilledTail() {
        var image=new Assembler.Image(4,List.<Assembler.Word>of(new Assembler.Word(0,"1010",7),new Assembler.Word(1,"0000",9)));
        assertEquals(2,RomFill.paddingStart(image,64,4));
        assertEquals(-1,RomFill.paddingStart(image,8,4));
        assertEquals(-1,RomFill.paddingStart(image,4,4));
    }
}
