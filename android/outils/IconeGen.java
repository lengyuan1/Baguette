import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Genere l'icone de l'application : un curseur blanc qui vise, avec des ondes bleues.
 * Sortie : res/mipmap-*dpi/ic_launcher.png + icon-512.png
 */
public final class IconeGen {

    public static void main(String[] args) throws Exception {
        File racine = args.length > 0 ? new File(args[0]) : new File(".");
        int[][] tailles = {
                {48, 1}, {72, 1}, {96, 1}, {144, 1}, {192, 1},
        };
        String[] dossiers = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};

        BufferedImage grand = dessiner(1024);
        for (int i = 0; i < tailles.length; i++) {
            File dossier = new File(racine, "res/mipmap-" + dossiers[i]);
            dossier.mkdirs();
            ImageIO.write(redimensionner(grand, tailles[i][0]),
                    "png", new File(dossier, "ic_launcher.png"));
        }
        ImageIO.write(redimensionner(grand, 512), "png", new File(racine, "icon-512.png"));
        System.out.println("icones ecrites");
    }

    private static BufferedImage dessiner(int taille) {
        BufferedImage img = new BufferedImage(taille, taille, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float t = taille;

        // fond : carre arrondi, degrade froid
        float rayon = t * 0.225f;
        RoundRectangle2D fond = new RoundRectangle2D.Float(0, 0, t, t, rayon * 2, rayon * 2);
        g.setPaint(new GradientPaint(0, 0, new Color(0x222B39), 0, t, new Color(0x080B10)));
        g.fill(fond);
        g.setClip(fond);

        // halo bleu diffus en haut
        g.setPaint(new RadialGradientPaint(new Point2D.Float(t * 0.5f, t * 0.12f), t * 0.78f,
                new float[]{0f, 1f},
                new Color[]{new Color(0x3A, 0x4B, 0x84, 0xF7), new Color(0x00, 0x4B, 0x84, 0xF7)}));
        g.fill(fond);
        g.setClip(null);

        // curseur, reduit et centre
        g.translate(t * 0.06f, t * 0.04f);
        g.scale(0.86, 0.86);
        GeneralPath curseur = new GeneralPath();
        curseur.moveTo(t * 0.285f, t * 0.175f);
        curseur.lineTo(t * 0.285f, t * 0.795f);
        curseur.lineTo(t * 0.425f, t * 0.655f);
        curseur.lineTo(t * 0.515f, t * 0.865f);
        curseur.lineTo(t * 0.615f, t * 0.820f);
        curseur.lineTo(t * 0.525f, t * 0.615f);
        curseur.lineTo(t * 0.710f, t * 0.585f);
        curseur.closePath();

        // legere ombre portee
        g.setColor(new Color(0, 0, 0, 90));
        g.translate(t * 0.012f, t * 0.016f);
        g.fill(curseur);
        g.translate(-t * 0.012f, -t * 0.016f);

        g.setColor(Color.WHITE);
        g.fill(curseur);

        // ondes : trois arcs partant de la pointe
        g.setStroke(new BasicStroke(t * 0.052f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        float cx = t * 0.70f;
        float cy = t * 0.26f;
        Color[] bleus = {new Color(0x9CC4FF), new Color(0x6EA4FF), new Color(0x4B84F7)};
        for (int i = 0; i < 3; i++) {
            float r = t * (0.115f + i * 0.083f);
            g.setColor(bleus[i]);
            g.draw(new Arc2D.Float(cx - r, cy - r, r * 2, r * 2, 96, 96, Arc2D.OPEN));
        }

        g.dispose();
        return img;
    }

    private static BufferedImage redimensionner(BufferedImage source, int cote) {
        BufferedImage img = new BufferedImage(cote, cote, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(source, 0, 0, cote, cote, null);
        g.dispose();
        return img;
    }
}

