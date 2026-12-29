package dev.soulclient.pvp.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** Line icons on a 24-unit grid, rasterized at the exact size they are shown. */
public enum Icons {
	SHIRT {
		void paint(Graphics2D g) {
			g.draw(poly(8, 3.5, 3, 6.5, 5, 11.5, 7.5, 10.5, 7.5, 20.5, 16.5, 20.5, 16.5, 10.5, 19, 11.5, 21, 6.5, 16, 3.5));
			g.draw(new Arc2D.Double(8, 0.5, 8, 6.5, 180, 180, Arc2D.OPEN));
		}
	},
	CHAT {
		void paint(Graphics2D g) {
			g.draw(new RoundRectangle2D.Double(3, 4, 18, 13, 5, 5));
			g.fill(poly(7, 16.5, 7, 21, 12, 16.5));
			g.draw(new Line2D.Double(7.5, 9, 16.5, 9));
			g.draw(new Line2D.Double(7.5, 12.5, 13, 12.5));
		}
	},
	CLOCK {
		void paint(Graphics2D g) {
			g.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
			g.draw(new Line2D.Double(12, 7.5, 12, 12));
			g.draw(new Line2D.Double(12, 12, 15.5, 14));
		}
	},
	MOUSE {
		void paint(Graphics2D g) {
			g.draw(new RoundRectangle2D.Double(6, 3, 12, 18, 12, 12));
			g.draw(new Line2D.Double(12, 3.5, 12, 10.5));
			g.draw(new Line2D.Double(6.5, 10.5, 17.5, 10.5));
		}
	},
	KEYS {
		void paint(Graphics2D g) {
			g.draw(new RoundRectangle2D.Double(9, 3.5, 6, 6, 2, 2));
			g.draw(new RoundRectangle2D.Double(1.5, 13, 6, 6, 2, 2));
			g.draw(new RoundRectangle2D.Double(9, 13, 6, 6, 2, 2));
			g.draw(new RoundRectangle2D.Double(16.5, 13, 6, 6, 2, 2));
		}
	},
	SHIELD {
		void paint(Graphics2D g) {
			Path2D p = new Path2D.Double();
			p.moveTo(12, 2.5);
			p.lineTo(20, 5.5);
			p.curveTo(20, 13, 18, 18, 12, 21.5);
			p.curveTo(6, 18, 4, 13, 4, 5.5);
			p.closePath();
			g.draw(p);
		}
	},
	PIN {
		void paint(Graphics2D g) {
			Path2D p = new Path2D.Double();
			p.moveTo(12, 21.5);
			p.curveTo(7, 15.5, 5, 13, 5, 9.5);
			p.curveTo(5, 0.5, 19, 0.5, 19, 9.5);
			p.curveTo(19, 13, 17, 15.5, 12, 21.5);
			g.draw(p);
			g.draw(new Ellipse2D.Double(9.5, 7, 5, 5));
		}
	},
	POTION {
		void paint(Graphics2D g) {
			g.draw(new Line2D.Double(9, 3, 15, 3));
			g.draw(poly(10, 3.5, 10, 9, 4.5, 19, 6, 21, 18, 21, 19.5, 19, 14, 9, 14, 3.5));
			g.draw(new Line2D.Double(7, 15, 17, 15));
		}
	},
	AIM {
		void paint(Graphics2D g) {
			g.draw(new Ellipse2D.Double(5, 5, 14, 14));
			g.draw(new Line2D.Double(12, 1.5, 12, 8));
			g.draw(new Line2D.Double(12, 16, 12, 22.5));
			g.draw(new Line2D.Double(1.5, 12, 8, 12));
			g.draw(new Line2D.Double(16, 12, 22.5, 12));
		}
	},
	RUN {
		void paint(Graphics2D g) {
			g.draw(new Line2D.Double(4, 6, 10, 12));
			g.draw(new Line2D.Double(10, 12, 4, 18));
			g.draw(new Line2D.Double(13, 6, 19, 12));
			g.draw(new Line2D.Double(19, 12, 13, 18));
		}
	},
	SUN {
		void paint(Graphics2D g) {
			g.draw(new Ellipse2D.Double(8, 8, 8, 8));
			for (int i = 0; i < 8; i++) {
				double a = Math.PI / 4 * i;
				g.draw(new Line2D.Double(12 + Math.cos(a) * 7, 12 + Math.sin(a) * 7, 12 + Math.cos(a) * 9.8, 12 + Math.sin(a) * 9.8));
			}
		}
	},
	CUBE {
		void paint(Graphics2D g) {
			g.draw(poly(12, 2.5, 20.5, 7, 20.5, 17, 12, 21.5, 3.5, 17, 3.5, 7));
			g.draw(new Line2D.Double(12, 12, 12, 21));
			g.draw(new Line2D.Double(12, 12, 20, 7.5));
			g.draw(new Line2D.Double(12, 12, 4, 7.5));
		}
	},
	PLAY {
		void paint(Graphics2D g) {
			Path2D p = poly(8, 5, 19, 12, 8, 19);
			g.fill(p);
			g.draw(p);
		}
	},
	PEOPLE {
		void paint(Graphics2D g) {
			g.draw(new Ellipse2D.Double(5.5, 4.5, 7, 7));
			g.draw(new Arc2D.Double(2.5, 14, 13, 12, 0, 180, Arc2D.OPEN));
			g.draw(new Arc2D.Double(12, 4.5, 7, 7, -80, 160, Arc2D.OPEN));
			g.draw(new Arc2D.Double(11, 14.4, 11, 11, 0, 70, Arc2D.OPEN));
		}
	},
	GEAR {
		void paint(Graphics2D g) {
			g.draw(new Ellipse2D.Double(9, 9, 6, 6));
			g.draw(new Ellipse2D.Double(5.5, 5.5, 13, 13));
			for (int i = 0; i < 8; i++) {
				double a = Math.PI / 4 * i;
				g.draw(new Line2D.Double(12 + Math.cos(a) * 7, 12 + Math.sin(a) * 7, 12 + Math.cos(a) * 9.2, 12 + Math.sin(a) * 9.2));
			}
		}
	},
	/** The Soul flame. */
	SOUL {
		void paint(Graphics2D g) {
			Path2D p = new Path2D.Double();
			p.moveTo(12, 2.5);
			p.curveTo(13, 7, 19, 9, 19, 15);
			p.curveTo(19, 19, 16, 21.5, 12, 21.5);
			p.curveTo(8, 21.5, 5, 19, 5, 15);
			p.curveTo(5, 12, 7, 10.5, 8, 8.5);
			p.curveTo(9, 10.5, 10, 11, 10.5, 11);
			p.curveTo(10.5, 8, 10.5, 5, 12, 2.5);
			g.draw(p);
			g.fill(new Ellipse2D.Double(9.5, 14, 5, 5));
		}
	},
	POWER {
		void paint(Graphics2D g) {
			g.draw(new Arc2D.Double(4, 5, 16, 16, 120, 300, Arc2D.OPEN));
			g.draw(new Line2D.Double(12, 2.5, 12, 11));
		}
	},
	LAYOUT {
		void paint(Graphics2D g) {
			g.draw(new RoundRectangle2D.Double(3.5, 4.5, 17, 15, 4, 4));
			g.draw(new Line2D.Double(9.5, 4.5, 9.5, 19.5));
			g.draw(new Line2D.Double(9.5, 11, 20.5, 11));
		}
	},
	BOLT {
		void paint(Graphics2D g) {
			Path2D p = poly(13, 2.5, 5, 13.5, 11.5, 13.5, 10.5, 21.5, 19, 10, 12.5, 10);
			g.fill(p);
			g.draw(p);
		}
	},
	SWORD {
		void paint(Graphics2D g) {
			g.draw(poly(20.5, 3.5, 20.5, 7.5, 9.5, 18, 6, 14.5, 16.5, 3.5));
			g.draw(new Line2D.Double(4, 12.8, 11.2, 20));
			g.draw(new Line2D.Double(7, 17, 3.5, 20.5));
		}
	},
	EYE {
		void paint(Graphics2D g) {
			Path2D p = new Path2D.Double();
			p.moveTo(2.5, 12);
			p.curveTo(6, 4, 18, 4, 21.5, 12);
			p.curveTo(18, 20, 6, 20, 2.5, 12);
			p.closePath();
			g.draw(p);
			g.draw(new Ellipse2D.Double(9, 9, 6, 6));
		}
	},
	GAUGE {
		void paint(Graphics2D g) {
			g.draw(new Arc2D.Double(3, 4.5, 18, 18, -20, 220, Arc2D.OPEN));
			g.draw(new Line2D.Double(12, 14, 16.5, 8.5));
			g.fill(new Ellipse2D.Double(10.3, 12.3, 3.4, 3.4));
		}
	},
	TROPHY {
		void paint(Graphics2D g) {
			Path2D p = new Path2D.Double();
			p.moveTo(7, 3.5);
			p.lineTo(17, 3.5);
			p.curveTo(17, 10, 16, 14, 12, 14);
			p.curveTo(8, 14, 7, 10, 7, 3.5);
			p.closePath();
			g.draw(p);
			g.draw(new Arc2D.Double(2.5, 4, 9, 7, 90, 175, Arc2D.OPEN));
			g.draw(new Arc2D.Double(12.5, 4, 9, 7, -85, 175, Arc2D.OPEN));
			g.draw(new Line2D.Double(12, 14, 12, 19));
			g.draw(new Line2D.Double(8, 20, 16, 20));
		}
	},
	PLUS {
		void paint(Graphics2D g) {
			g.draw(new Line2D.Double(12, 5, 12, 19));
			g.draw(new Line2D.Double(5, 12, 19, 12));
		}
	},
	BACK {
		void paint(Graphics2D g) {
			g.draw(new Line2D.Double(4.5, 12, 19.5, 12));
			g.draw(new Line2D.Double(4.5, 12, 11, 5.5));
			g.draw(new Line2D.Double(4.5, 12, 11, 18.5));
		}
	},
	GLOBE {
		void paint(Graphics2D g) {
			g.draw(new Ellipse2D.Double(3, 3, 18, 18));
			g.draw(new Ellipse2D.Double(8, 3, 8, 18));
			g.draw(new Line2D.Double(3, 12, 21, 12));
		}
	},
	CHART {
		void paint(Graphics2D g) {
			g.draw(new Line2D.Double(5, 20, 5, 13));
			g.draw(new Line2D.Double(12, 20, 12, 4));
			g.draw(new Line2D.Double(19, 20, 19, 9));
		}
	};

	abstract void paint(Graphics2D g);

	private static Path2D poly(double... xy) {
		Path2D p = new Path2D.Double();
		p.moveTo(xy[0], xy[1]);
		for (int i = 2; i < xy.length; i += 2) {
			p.lineTo(xy[i], xy[i + 1]);
		}
		p.closePath();
		return p;
	}

	private static final Map<Integer, Integer> TEXTURES = new HashMap<>();

	public void draw(float cx, float cy, float size, int color) {
		int px = Math.max(8, Math.round(size * Draw.scale()));
		Integer tex = TEXTURES.get(px << 6 | ordinal());
		if (tex == null) {
			BufferedImage img = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = img.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			g.setColor(Color.WHITE);
			g.scale(px / 24.0, px / 24.0);
			g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			paint(g);
			g.dispose();
			tex = Fonts.upload(img);
			TEXTURES.put(px << 6 | ordinal(), tex);
		}
		float k = 1f / Draw.scale();
		float s = px * k;
		Draw.image(tex, Math.round((cx - s / 2) / k) * k, Math.round((cy - s / 2) / k) * k, s, s, 0, 0, 1, 1, color);
	}
}
