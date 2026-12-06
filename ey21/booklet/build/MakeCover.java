import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Build-time only: writes a plain grey placeholder cover jpg (arg 0 = output file). */
public class MakeCover {
    public static void main(String[] a) throws Exception {
        BufferedImage im = new BufferedImage(300, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setColor(Color.LIGHT_GRAY);
        g.fillRect(0, 0, 300, 400);
        g.setColor(Color.BLACK);
        g.drawString("Panel Control", 100, 200);
        ImageIO.write(im, "jpg", new File(a[0]));
    }
}
