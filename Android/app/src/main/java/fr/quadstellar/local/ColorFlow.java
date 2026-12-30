package fr.quadstellar.local;

/** Flux multicolore, relevé sur les six zones d'un Quadstellar à 50 %.
 * Les temps sont exprimés en ms dans le cycle de référence. Les teintes
 * sont ajustées pour le rendu lumineux, sans conserver d'images de la vidéo.
 */
final class ColorFlow {
    private ColorFlow() {}
    private static final int CYCLE = 3070;

    static double period(int speed) {
        // Seule la vitesse médiane a été mesurée.
        return CYCLE * .001 * Math.pow(5., (50 - speed) / 100.);
    }

    // Couples temps, couleur. Une seule teinte à la fois sur chaque branche.
    private static final int[][] KEYS = {
        {0,0xff231b, 170,0xff8750, 410,0xffbc68, 840,0xffec94, 1030,0xd3ffa1,
         1230,0x68f693, 1420,0x08e9b5, 1740,0x00d9eb, 2100,0x00c5ff, 2330,0x018cff,
         2470,0x1239ff, 2600,0x7323ff, 2730,0xe012dd, 2880,0xff1364, 2990,0xff1509},
        {0,0x7331ff, 160,0xf716e9, 300,0xff1d88, 470,0xff2e36, 640,0xff864f,
         890,0xffcca0, 1260,0xffe6bc, 1540,0xffefbd, 1660,0xa0f695, 1860,0x22edbd,
         2090,0x0cdeed, 2610,0x00c6ff, 2820,0x0096ff, 2970,0x0052ff},
        {0,0x06e2eb, 220,0x00e4d7, 330,0x00be89, 428,0x102e22, 530,0xf51404,
         660,0xff1810, 790,0xfb16bb, 930,0xff3049, 1130,0xff9770, 1380,0xffde9b,
         1830,0xffedb5, 2140,0xfff1de, 2360,0x84f8ed, 2590,0x13ebed},
        {0,0x4fe9c8, 310,0x19dfe2, 620,0x19c8ff, 920,0x3959ff, 1070,0xba46ff,
         1210,0xff3593, 1400,0xff291e, 1650,0xff8a39, 1970,0xffc563,
         2300,0xffe8a4, 2590,0xffefbd, 2780,0xb6ff96, 2960,0x5af6a2},
        {0,0xb5e784, 290,0x6edd81, 650,0x11df94, 960,0x06d6c6,
         1220,0x00aefc, 1600,0x006dff, 1890,0x073afa, 2130,0x1412ee,
         2280,0x6920ff, 2400,0xe417ac, 2490,0xff1608, 2650,0xff7931, 2870,0xffdb77},
        {0,0xddffd9, 300,0x3df8c4, 530,0x00dfee, 800,0x00a1ff, 1140,0x036dff,
         1450,0x1645ff, 1610,0x4141ff, 1770,0xb729ff, 1900,0xff15ae,
         2050,0xff3420, 2220,0xffa677, 2440,0xffe5b3, 2790,0xfff4da}
    };

    static int sample(int zone,double t) {
        int[] track=KEYS[zone];
        double at=t*CYCLE;
        int i=0;
        while(i+2<track.length && track[i+2]<=at) i+=2;
        boolean last=i+2==track.length;
        int end=last?CYCLE:track[i+2];
        double f=(at-track[i])/(end-track[i]);
        int a=track[i+1], b=last?track[1]:track[i+3];
        int rgb=0xff000000;
        for(int shift=0;shift<24;shift+=8) {
            int u=(a>>shift)&255, v=(b>>shift)&255;
            rgb|=((int)Math.round(u+(v-u)*f))<<shift;
        }
        return rgb;
    }
}
