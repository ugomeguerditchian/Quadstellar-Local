using System;
using System.Diagnostics;
using System.Windows;
using System.Windows.Media;

namespace Quadstellar;

/// <summary>Façade du Quadstellar d'origine. Le rythme de rafraîchissement est celui du relais.</summary>
public sealed class CaseView : FrameworkElement
{
    // Même repère que le modèle Android, avec l'axe vertical orienté vers le bas.
    private static readonly Geometry Shell = Shape("M2,19 L2,55 7,68 61,99 64,99 84,84 99,64 99,61 68,7 55,2 19,2 Z");
    private static readonly Geometry Glass = Shape("M9,39 L9,63 10.5,66 60,94.5 63,94.5 81,81 94.5,63 94.5,60 66,10.5 63,9 39,9 36,10 10,36 Z");
    private static readonly Geometry Mark = Shape("F0 M-5,-3 L-3.1,-4.8 3.1,-4.8 5,-3 5,2.4 1.4,5.8 .1,4.2 -2.3,4.2 -5,1.6 Z M-.84,-2.8 L-2.2,-2.8 -3,-2 -3,1 -1.7,2.3 -.84,2.3 Z M.84,-2.8 L2.2,-2.8 3,-2 3,1.5 .84,3.5 Z");
    private static readonly Geometry Bezel = Shape("M0,-21.6 L21.6,0 0,21.6 -21.6,0 Z");
    private static readonly Geometry Button = Shape("M0,-14.5 L14.5,0 0,14.5 -14.5,0 Z");
    private static readonly Geometry Sectors = BuildSectors();
    private static readonly DrawingGroup Body = Record(DrawBody);
    private static readonly DrawingGroup Rotor = Record(DrawRotor);
    private static readonly DrawingGroup Panes = Record(DrawPanes);
    private static readonly DrawingGroup Cap = Record(DrawCap);
    private static readonly RotateTransform[] Turns = [Fixed(new RotateTransform(0)), Fixed(new RotateTransform(90)),
        Fixed(new RotateTransform(180)), Fixed(new RotateTransform(270))];
    private readonly DrawingGroup?[] layers = new DrawingGroup?[6];
    private readonly int[] last = [-1, -1, -1, -1, -1, -1];
    private readonly Stopwatch motion = Stopwatch.StartNew();

    public CaseView()
    {
        IsHitTestVisible = false;
        System.Windows.Automation.AutomationProperties.SetName(this, "Aperçu de la façade du Quadstellar");
        SetLights([0, 0, 0, 0, 0, 0]);
    }

    /// <summary>Haut, droite, bas, gauche, contour et centre. Les intensités sont déjà appliquées.</summary>
    public void SetLights(int[] rgb)
    {
        ArgumentNullException.ThrowIfNull(rgb);
        if (rgb.Length < 6) throw new ArgumentException("Six couleurs sont nécessaires.", nameof(rgb));
        for (int i = 0; i < 6; i++)
        {
            int value = rgb[i] & 0xFFFFFF;
            if (value == last[i]) continue;
            var color = C(value);
            layers[i] = i switch
            {
                4 => Record(dc => DrawRim(dc, color)),
                5 => Record(dc => DrawMark(dc, color)),
                _ => Record(dc => DrawStrip(dc, color))
            };
            last[i] = value;
        }
        InvalidateVisual();
    }

    protected override void OnRender(DrawingContext dc)
    {
        double scale = Math.Min(ActualWidth / 211, ActualHeight / 214);
        if (scale <= 0) return;
        dc.PushTransform(new MatrixTransform(scale, 0, 0, scale, ActualWidth * .5, ActualHeight * .5 - scale * 2));
        dc.DrawDrawing(Body);
        double t = motion.Elapsed.TotalSeconds;
        for (int i = 0; i < 4; i++)
        {
            // Mouvement décoratif derrière le verre. Aucune mesure de régime n'est simulée.
            dc.PushTransform(Turns[i]);
            dc.PushTransform(new RotateTransform((t * (46 + i * 2) + i * 15) % 360, 49, 49));
            dc.DrawDrawing(Rotor);
            dc.Pop();
            dc.Pop();
        }
        dc.DrawDrawing(Panes);
        for (int i = 0; i < 4; i++)
        {
            dc.PushTransform(Turns[i]);
            dc.DrawDrawing(layers[i]);
            dc.Pop();
        }
        dc.DrawDrawing(layers[4]);
        dc.DrawDrawing(Cap);
        dc.DrawDrawing(layers[5]);
        dc.Pop();
    }

    // Les pièces fixes et les éclairages inchangés restent des dessins vectoriels figés.
    private static DrawingGroup Record(Action<DrawingContext> draw)
    {
        var group = new DrawingGroup();
        using (var context = group.Open()) draw(context);
        return Fixed(group);
    }
    private static T Fixed<T>(T obj) where T : Freezable { obj.Freeze(); return obj; }
    private static Geometry Shape(string path) => Fixed(Geometry.Parse(path));
    private static Color C(int rgb, byte a = 255) => Color.FromArgb(a, (byte)(rgb >> 16), (byte)(rgb >> 8), (byte)rgb);
    private static SolidColorBrush Paint(int rgb, byte a = 255) => new(C(rgb, a));
    private static Pen Line(Brush brush, double width) => new(brush, width) { LineJoin = PenLineJoin.Round };
    private static LinearGradientBrush Fade(double x1, double y1, double x2, double y2,
        params (double at, Color color)[] stops)
    {
        var b = new LinearGradientBrush { MappingMode = BrushMappingMode.Absolute, StartPoint = new(x1,y1), EndPoint = new(x2,y2) };
        foreach (var (at, color) in stops) b.GradientStops.Add(new GradientStop(color, at));
        return b;
    }
    private static void Glow(DrawingContext dc, double x, double y, double rx, double ry, Color c, byte opacity)
    {
        var b = new RadialGradientBrush();
        b.GradientStops.Add(new GradientStop(c with { A = opacity }, 0));
        b.GradientStops.Add(new GradientStop(c with { A = (byte)(opacity * .54) }, .37));
        b.GradientStops.Add(new GradientStop(c with { A = 0 }, 1));
        dc.DrawEllipse(b, null, new Point(x, y), rx, ry);
    }

    private static void DrawBody(DrawingContext dc)
    {
        Glow(dc, 0, 2, 104, 104, C(0x435B78), 66);
        Glow(dc, 0, 101, 99, 6, Colors.Black, 202);
        foreach (int side in new[] { -1, 1 })
        {
            dc.PushTransform(new ScaleTransform(side, 1));
            Glow(dc, 60, 103, 27, 3, Colors.Black, 255);
            dc.DrawRoundedRectangle(Paint(0x03070B), null, new Rect(53, 95, 16, 8), 1.5, 1.5);
            dc.DrawGeometry(Fade(54, 97, 68, 97, (0,C(0x212B33)), (.26,C(0x526372)), (1,C(0x15202B))),
                null, Shape("M53,93 L69,93 68,100 54,100 Z"));
            dc.Pop();

            foreach (int vertical in new[] { -1, 1 })
            {
                dc.PushTransform(new ScaleTransform(side, vertical));
                var metal = Fade(50-44*side, 50-55*vertical, 50+44*side, 50+55*vertical,
                    (0,C(0xC2CEDA)), (.32,C(0x687785)), (.56,C(0x394857)), (.8,C(0x253444)), (1,C(0x1B2431)));
                dc.DrawGeometry(Paint(0x06090F), Line(Paint(0x04070D),2.6), Shell);
                dc.DrawGeometry(Fade(14, 14, 45, 50, (0,C(0x384353)), (.58,C(0x111823)), (1,C(0x05080C))),
                    Line(metal,1.4), Shell);
                dc.DrawGeometry(Fade(2, 29, 11, 34, (0,C(0x404B59)), (.45,C(0x171F29)), (1,C(0x0B1118))),
                    null, Shape("M2.6,19.5 L2.6,55 7.6,67.6 11,65 10,36 Z"));
                dc.DrawGeometry(Fade(27, 2, 31, 10, (0,C(0x323F4E)), (1,C(0x080D14))),
                    null, Shape("M19.5,2.6 L55,2.6 67.6,7.6 65,11 36,10 Z"));
                dc.DrawGeometry(Paint(0x080D13), null, Shape("M2.6,19.5 L19.5,2.6 36,10 10,36 Z"));
                dc.DrawGeometry(Paint(0x03060A), Line(Paint(0x020407),3.7), Glass);
                dc.DrawGeometry(Paint(0x0F1620), Line(metal,1.65), Glass);
                dc.DrawEllipse(Paint(0x080F18), Line(Paint(0x27323D),.8), new Point(49,49), 31.7, 31.7);
                dc.DrawEllipse(null,Line(Paint(0x18202B),1.1),new Point(49,49),30,30);
                dc.Pop();
            }
        }
    }

    private static void DrawRotor(DrawingContext dc)
    {
        dc.PushTransform(new TranslateTransform(49,49));
        var blade = Shape("M-5,-5 C-9,-11 -18,-21 -9,-27 Q-3,-29 3,-28 C-1,-23 -3,-17 4,-6 Z");
        var anodized = Fade(-12,-19,1,-17,(0,C(0x15212D)),(.55,C(0x283642)),(1,C(0x141E29)));
        for (int j = 0; j < 9; j++)
        {
            dc.PushTransform(new RotateTransform(40*j));
            dc.DrawGeometry(anodized, Line(Paint(0x384858, 112),.35), blade);
            dc.Pop();
        }
        dc.DrawEllipse(Paint(0x0B1119),Line(Paint(0x33404F),.75),new Point(),8,8);
        dc.DrawEllipse(Paint(0x1A2330),Line(Paint(0x283542),.6),new Point(),6,6);
        dc.Pop();
    }

    private static void DrawPanes(DrawingContext dc)
    {
        foreach (int side in new[] { -1, 1 })
        foreach (int vertical in new[] { -1, 1 })
        {
            dc.PushTransform(new ScaleTransform(side, vertical));
            dc.PushClip(Glass);
            dc.DrawGeometry(Fade(50-39*side,50-31*vertical,50+39*side,50+31*vertical,
                (0,C(0x627082,180)), (.29,C(0x424F60,158)), (.73,C(0x1C2633,122)), (1,C(0x101822,145))), null, Glass);
            // Reflet d'une longue source de lumière sur les quatre volets inclinés.
            double offset = side == vertical ? 47 : 58;
            double x = 50 + (offset-50)*side;
            dc.DrawGeometry(Fade(x-40*side,50-12*vertical,x+40*side,50+12*vertical,
                (0,C(0x99ADC4,0)), (.495,C(0xB5C9E0,24)), (.505,C(0x09121A,17)), (1,C(0x09121A,8))), null, Glass);
            dc.DrawGeometry(null,Line(Paint(0x04070D,145),2.2),Glass);
            dc.Pop();
            var bevel = Fade(50-34*side,50-43*vertical,50+34*side,50+43*vertical,
                (0,C(0xE2E9EC)), (.27,C(0x86919D)), (.41,C(0x4F5B6E)), (.8,C(0x202B36)), (1,C(0x536273)));
            dc.DrawGeometry(null, Line(bevel,.74), Glass);
            dc.Pop();
        }
    }

    private static double Power(Color c) => Math.Max(c.R, Math.Max(c.G,c.B)) / 255.0;
    private static Color Lit(Color c, double white, double gain = 1)
    {
        double peak = 255 * Power(c);
        byte Channel(byte n) => (byte)Math.Clamp((n + (peak - n) * white) * gain, 0, 255);
        return Color.FromRgb(Channel(c.R), Channel(c.G), Channel(c.B));
    }
    private static void DrawStrip(DrawingContext dc, Color c)
    {
        dc.DrawRectangle(Fade(-2.8,-30,2.8,-30,(0,C(0x101921)),(.14,C(0x647584)),(.36,C(0x0B121C)),(1,C(0x27343E))),
            null, new Rect(-2.8,-56.5,5.6,37.2));
        dc.DrawRectangle(Paint(0x202C39),null,new Rect(-1.6,-56.5,3.2,37));
        if (Power(c) == 0) return;
        Glow(dc,0,-38,22,45,c,77);
        Glow(dc,0,-38,9,38,c,143);
        Glow(dc,0,-56,6,9,c,81);
        dc.DrawRectangle(Fade(-1.65,-38,1.65,-38,(0,c),(.35,Lit(c,.26,1.1)),(.57,Lit(c,.28,1.1)),(1,c)),
            null,new Rect(-1.65,-56.5,3.3,37));
    }

    private static Geometry BuildSectors()
    {
        var sectors = new StreamGeometry();
        using (var geo = sectors.Open())
        {
            for (int side = 0; side < 4; side++)
            {
                Point At(double radius, double position)
                {
                    double x = radius * position, y = radius * (position-1);
                    return side switch { 0 => new(x,y), 1 => new(-y,x), 2 => new(-x,-y), _ => new(y,-x) };
                }
                for (int k = 0; k < 6; k++)
                {
                    double a = (k+.058)/6, b = (k+.942)/6;
                    geo.BeginFigure(At(21,a),true,true);
                    geo.LineTo(At(21,b),true,false);
                    geo.LineTo(At(15.4,b),true,false);
                    geo.LineTo(At(15.4,a),true,false);
                }
            }
        }
        return Fixed(sectors);
    }
    private static void DrawRim(DrawingContext dc, Color c)
    {
        dc.DrawGeometry(Paint(0x04060C),Line(Paint(0x404E5E),.65),Bezel);
        dc.DrawGeometry(Paint(0x1D2835),null,Sectors);
        if (Power(c) == 0) return;
        Glow(dc,0,0,37,37,c,79);
        dc.DrawGeometry(Fade(-4,-17,4,19,(0,Lit(c,.22,1.09)),(.55,c),(1,Lit(c,0,.68))),null,Sectors);
    }
    private static void DrawCap(DrawingContext dc)
    {
        dc.DrawGeometry(Fade(-10,-8,10,9,(0,C(0x363E4D)),(.56,C(0x171F29)),(1,C(0x080D14))),
            Line(Fade(-6,-8,7,9,(0,C(0x91A4B7)),(1,C(0x344252))),.85),Button);
    }
    private static void DrawMark(DrawingContext dc, Color c)
    {
        dc.DrawGeometry(Paint(0x0A111A), null, Mark);
        if (Power(c) == 0) return;
        Glow(dc,0,0,11,11,c,85);
        dc.DrawGeometry(new SolidColorBrush(Lit(c,.09,1.08)),null,Mark);
    }
}
