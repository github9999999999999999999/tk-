package com.bob.chengzi.ui.lianshi;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * v24 四入口与模式页图标：程序矢量绘制，坐标与颜色原样移植自旧自写版 ModeIconView
 * （research/body4.java），100 单位坐标系。type: 0 入门经典=发光的书 1 本地导入=文件夹+书
 * 2 感应录=书+心形涟漪 3 金融=金币折线 4 思维=灯泡 5 阅读=展开的书
 * 7 比价=天平¥金币 8 金钱鼠=卡通老鼠抱金币 9 健康=药葫芦红十字 20 写小说=稿纸+毛笔
 * 21 AI漫画=漫画分格页+气泡 22 AI出图=相片画框+AI星光。
 */
public class ModeIconView extends View {
    private final int type;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public ModeIconView(android.content.Context context, int type) { super(context); this.type = type; }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float u = Math.min(w, h) / 100f;
        p.setStyle(Paint.Style.FILL);
        if (type == 0) {
            // 光晕
            p.setColor(Color.argb(70, 232, 197, 120));
            c.drawCircle(50*u, 46*u, 40*u, p);
            // 书本
            p.setColor(Color.rgb(140, 32, 48));
            android.graphics.RectF book = new android.graphics.RectF(24*u, 26*u, 76*u, 78*u);
            c.drawRoundRect(book, 7*u, 7*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawRoundRect(new android.graphics.RectF(32*u, 33*u, 70*u, 71*u), 4*u, 4*u, p);
            p.setColor(Color.rgb(201, 150, 46));
            c.drawRect(32*u, 33*u, 38*u, 71*u, p);
            p.setStrokeWidth(3.2f*u); p.setStyle(Paint.Style.STROKE);
            p.setColor(Color.rgb(176, 96, 32)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(44*u, 45*u, 64*u, 45*u, p);
            c.drawLine(44*u, 55*u, 64*u, 55*u, p);
            c.drawLine(44*u, 65*u, 58*u, 65*u, p);
            // 星芒
            p.setStyle(Paint.Style.FILL); p.setColor(Color.rgb(232, 197, 120));
            star(c, 80*u, 20*u, 7*u); star(c, 18*u, 16*u, 5*u);
        } else if (type == 1) {
            // 文件夹
            p.setColor(Color.rgb(232, 197, 120));
            c.drawRoundRect(new android.graphics.RectF(14*u, 30*u, 46*u, 44*u), 6*u, 6*u, p);
            p.setColor(Color.rgb(201, 150, 46));
            c.drawRoundRect(new android.graphics.RectF(14*u, 38*u, 86*u, 80*u), 8*u, 8*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawRoundRect(new android.graphics.RectF(30*u, 46*u, 70*u, 74*u), 4*u, 4*u, p);
            p.setStrokeWidth(3.2f*u); p.setStyle(Paint.Style.STROKE);
            p.setColor(Color.rgb(140, 32, 48)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(38*u, 57*u, 62*u, 57*u, p);
            c.drawLine(38*u, 66*u, 56*u, 66*u, p);
        } else if (type == 3) {
            // 金融：金币+上升折线
            p.setColor(Color.rgb(201, 150, 46));
            c.drawCircle(38*u, 62*u, 24*u, p);
            p.setColor(Color.rgb(232, 197, 120));
            c.drawCircle(38*u, 62*u, 18*u, p);
            p.setColor(Color.rgb(140, 32, 48));
            p.setTextSize(26*u); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("serif", Typeface.BOLD));
            c.drawText("¥", 38*u, 72*u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5f*u);
            p.setColor(Color.rgb(198, 34, 46)); p.setStrokeCap(Paint.Cap.ROUND);
            android.graphics.Path line = new android.graphics.Path();
            line.moveTo(52*u, 66*u); line.lineTo(66*u, 50*u);
            line.lineTo(76*u, 58*u); line.lineTo(90*u, 34*u);
            c.drawPath(line, p);
            p.setStyle(Paint.Style.FILL);
            android.graphics.Path arrow = new android.graphics.Path();
            arrow.moveTo(90*u, 26*u); arrow.lineTo(94*u, 40*u); arrow.lineTo(80*u, 36*u);
            arrow.close(); c.drawPath(arrow, p);
        } else if (type == 4) {
            // 思维：灯泡
            p.setColor(Color.argb(70, 232, 197, 120));
            c.drawCircle(50*u, 44*u, 36*u, p);
            p.setColor(Color.rgb(242, 193, 78));
            c.drawCircle(50*u, 42*u, 24*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawCircle(42*u, 34*u, 8*u, p);
            p.setColor(Color.rgb(122, 102, 82));
            c.drawRoundRect(new android.graphics.RectF(40*u, 64*u, 60*u, 72*u), 3*u, 3*u, p);
            c.drawRoundRect(new android.graphics.RectF(43*u, 74*u, 57*u, 80*u), 3*u, 3*u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4f*u);
            p.setColor(Color.rgb(201, 150, 46)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(50*u, 6*u, 50*u, 13*u, p);
            c.drawLine(16*u, 20*u, 21*u, 26*u, p);
            c.drawLine(84*u, 20*u, 79*u, 26*u, p);
        } else if (type == 5) {
            // 阅读：展开的书
            p.setColor(Color.rgb(140, 32, 48));
            android.graphics.Path cover = new android.graphics.Path();
            cover.moveTo(50*u, 30*u);
            cover.cubicTo(38*u, 20*u, 22*u, 18*u, 12*u, 22*u);
            cover.lineTo(12*u, 76*u);
            cover.cubicTo(22*u, 72*u, 38*u, 74*u, 50*u, 82*u);
            cover.cubicTo(62*u, 74*u, 78*u, 72*u, 88*u, 76*u);
            cover.lineTo(88*u, 22*u);
            cover.cubicTo(78*u, 18*u, 62*u, 20*u, 50*u, 30*u);
            cover.close(); c.drawPath(cover, p);
            p.setColor(Color.rgb(255, 248, 236));
            android.graphics.Path pg = new android.graphics.Path();
            pg.moveTo(50*u, 36*u);
            pg.cubicTo(40*u, 28*u, 26*u, 26*u, 18*u, 29*u);
            pg.lineTo(18*u, 69*u);
            pg.cubicTo(26*u, 66*u, 40*u, 68*u, 50*u, 75*u);
            pg.cubicTo(60*u, 68*u, 74*u, 66*u, 82*u, 69*u);
            pg.lineTo(82*u, 29*u);
            pg.cubicTo(74*u, 26*u, 60*u, 28*u, 50*u, 36*u);
            pg.close(); c.drawPath(pg, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3f*u);
            p.setColor(Color.rgb(176, 96, 32)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(50*u, 36*u, 50*u, 75*u, p);
            c.drawLine(25*u, 40*u, 42*u, 44*u, p);
            c.drawLine(25*u, 51*u, 42*u, 55*u, p);
            c.drawLine(58*u, 44*u, 75*u, 40*u, p);
            c.drawLine(58*u, 55*u, 75*u, 51*u, p);
            p.setStyle(Paint.Style.FILL); p.setColor(Color.rgb(232, 197, 120));
            star(c, 86*u, 12*u, 6*u);
        } else if (type == 6) {
            // TVBox：电视+播放键
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4.5f*u);
            p.setColor(Color.rgb(122, 102, 82)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(50*u, 26*u, 30*u, 8*u, p);
            c.drawLine(50*u, 26*u, 72*u, 10*u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(140, 32, 48));
            c.drawRoundRect(new android.graphics.RectF(10*u, 26*u, 90*u, 82*u), 10*u, 10*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawRoundRect(new android.graphics.RectF(17*u, 33*u, 83*u, 75*u), 7*u, 7*u, p);
            p.setColor(Color.rgb(198, 34, 46));
            android.graphics.Path play = new android.graphics.Path();
            play.moveTo(42*u, 42*u); play.lineTo(42*u, 66*u); play.lineTo(63*u, 54*u);
            play.close(); c.drawPath(play, p);
            p.setColor(Color.rgb(201, 150, 46));
            c.drawRoundRect(new android.graphics.RectF(38*u, 84*u, 62*u, 89*u), 2.5f*u, 2.5f*u, p);
        } else if (type == 7) {
            // 比价：天平
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5f*u);
            p.setColor(Color.rgb(140, 32, 48)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(50*u, 14*u, 50*u, 78*u, p);
            c.drawLine(16*u, 24*u, 84*u, 24*u, p);
            c.drawLine(34*u, 88*u, 66*u, 88*u, p);
            p.setStrokeWidth(3f*u); p.setColor(Color.rgb(122, 102, 82));
            c.drawLine(16*u, 24*u, 6*u, 46*u, p);
            c.drawLine(16*u, 24*u, 26*u, 46*u, p);
            c.drawLine(84*u, 24*u, 74*u, 46*u, p);
            c.drawLine(84*u, 24*u, 94*u, 46*u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(201, 150, 46));
            android.graphics.Path pan1 = new android.graphics.Path();
            pan1.moveTo(2*u, 46*u); pan1.quadTo(16*u, 62*u, 30*u, 46*u); pan1.close();
            c.drawPath(pan1, p);
            android.graphics.Path pan2 = new android.graphics.Path();
            pan2.moveTo(70*u, 46*u); pan2.quadTo(84*u, 62*u, 98*u, 46*u); pan2.close();
            c.drawPath(pan2, p);
            p.setColor(Color.rgb(198, 34, 46));
            c.drawCircle(50*u, 14*u, 6*u, p);
            p.setColor(Color.rgb(232, 197, 120));
            c.drawCircle(16*u, 40*u, 7*u, p);
            p.setColor(Color.rgb(140, 32, 48));
            p.setTextSize(11*u); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("serif", Typeface.BOLD));
            c.drawText("¥", 16*u, 44*u, p);
        } else if (type == 8) {
            // 金钱鼠：卡通老鼠抱金币（扁平填充，与现有图标同画风，无底无白边）
            // 尾巴（先画，绕到身后右侧卷起）
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4.5f*u);
            p.setColor(Color.rgb(216, 150, 150)); p.setStrokeCap(Paint.Cap.ROUND);
            android.graphics.Path tail = new android.graphics.Path();
            tail.moveTo(74*u, 74*u);
            tail.cubicTo(92*u, 76*u, 96*u, 58*u, 88*u, 48*u);
            c.drawPath(tail, p);
            p.setStyle(Paint.Style.FILL);
            // 耳朵
            p.setColor(Color.rgb(150, 134, 120));
            c.drawCircle(27*u, 25*u, 14*u, p);
            c.drawCircle(73*u, 25*u, 14*u, p);
            p.setColor(Color.rgb(242, 194, 190));
            c.drawCircle(27*u, 25*u, 7.5f*u, p);
            c.drawCircle(73*u, 25*u, 7.5f*u, p);
            // 头身（圆润一体）
            p.setColor(Color.rgb(172, 154, 138));
            c.drawOval(new android.graphics.RectF(19*u, 20*u, 81*u, 82*u), p);
            // 肚皮/口鼻浅色区
            p.setColor(Color.rgb(255, 248, 236));
            c.drawOval(new android.graphics.RectF(34*u, 44*u, 66*u, 66*u), p);
            // 眼睛（带高光）
            p.setColor(Color.rgb(43, 33, 24));
            c.drawCircle(38*u, 42*u, 4.2f*u, p);
            c.drawCircle(62*u, 42*u, 4.2f*u, p);
            p.setColor(Color.WHITE);
            c.drawCircle(39.5f*u, 40.5f*u, 1.5f*u, p);
            c.drawCircle(63.5f*u, 40.5f*u, 1.5f*u, p);
            // 鼻子+门牙
            p.setColor(Color.rgb(216, 110, 120));
            c.drawOval(new android.graphics.RectF(45.5f*u, 50*u, 54.5f*u, 57*u), p);
            p.setColor(Color.WHITE);
            c.drawRoundRect(new android.graphics.RectF(46.5f*u, 58*u, 53.5f*u, 64*u), 1.5f*u, 1.5f*u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f*u);
            p.setColor(Color.rgb(150, 134, 120));
            c.drawLine(50*u, 58*u, 50*u, 64*u, p);
            // 胡须
            p.setStrokeWidth(2.2f*u); p.setColor(Color.rgb(122, 102, 82));
            c.drawLine(33*u, 53*u, 16*u, 49*u, p);
            c.drawLine(33*u, 57*u, 17*u, 59*u, p);
            c.drawLine(67*u, 53*u, 84*u, 49*u, p);
            c.drawLine(67*u, 57*u, 83*u, 59*u, p);
            p.setStyle(Paint.Style.FILL);
            // 抱着的金币
            p.setColor(Color.rgb(201, 150, 46));
            c.drawCircle(50*u, 77*u, 18*u, p);
            p.setColor(Color.rgb(242, 193, 78));
            c.drawCircle(50*u, 77*u, 13.5f*u, p);
            p.setColor(Color.rgb(140, 32, 48));
            p.setTextSize(19*u); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("serif", Typeface.BOLD));
            c.drawText("¥", 50*u, 84*u, p);
            // 两只前爪搭在金币边上
            p.setColor(Color.rgb(150, 134, 120));
            c.drawOval(new android.graphics.RectF(28*u, 68*u, 40*u, 78*u), p);
            c.drawOval(new android.graphics.RectF(60*u, 68*u, 72*u, 78*u), p);
            p.setColor(Color.rgb(242, 194, 190));
            c.drawCircle(34*u, 73*u, 2.6f*u, p);
            c.drawCircle(66*u, 73*u, 2.6f*u, p);
        } else if (type == 9) {
            // 健康（中医）：药葫芦 + 草药叶 + 红十字（扁平填充，无底无白边）
            // 草药叶（先画，探出葫芦口右上方）
            p.setColor(Color.rgb(96, 150, 84));
            android.graphics.Path leaf = new android.graphics.Path();
            leaf.moveTo(52*u, 18*u);
            leaf.cubicTo(58*u, 4*u, 76*u, 2*u, 88*u, 6*u);
            leaf.cubicTo(86*u, 20*u, 72*u, 28*u, 56*u, 24*u);
            leaf.close(); c.drawPath(leaf, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.6f*u);
            p.setColor(Color.rgb(64, 110, 58)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(54*u, 21*u, 84*u, 9*u, p);
            p.setStyle(Paint.Style.FILL);
            // 葫芦嘴/塞子
            p.setColor(Color.rgb(140, 32, 48));
            c.drawRoundRect(new android.graphics.RectF(44*u, 8*u, 56*u, 17*u), 3*u, 3*u, p);
            // 上肚（小）下肚（大）
            p.setColor(Color.rgb(232, 197, 120));
            c.drawCircle(50*u, 32*u, 16*u, p);
            p.setColor(Color.rgb(214, 164, 65));
            c.drawCircle(50*u, 66*u, 27*u, p);
            // 高光
            p.setColor(Color.argb(110, 255, 248, 236));
            c.drawOval(new android.graphics.RectF(36*u, 50*u, 48*u, 68*u), p);
            // 腰间红绳结
            p.setColor(Color.rgb(198, 34, 46));
            c.drawRoundRect(new android.graphics.RectF(35*u, 43*u, 65*u, 49*u), 3*u, 3*u, p);
            c.drawCircle(50*u, 46*u, 4*u, p);
            // 奶白圆牌 + 红十字
            p.setColor(Color.rgb(255, 248, 236));
            c.drawCircle(50*u, 68*u, 14.5f*u, p);
            p.setColor(Color.rgb(198, 34, 46));
            c.drawRoundRect(new android.graphics.RectF(46.5f*u, 58*u, 53.5f*u, 78*u), 2*u, 2*u, p);
            c.drawRoundRect(new android.graphics.RectF(40*u, 64.5f*u, 60*u, 71.5f*u), 2*u, 2*u, p);
            // 底部小草叶点缀
            p.setColor(Color.rgb(96, 150, 84));
            android.graphics.Path leaf2 = new android.graphics.Path();
            leaf2.moveTo(24*u, 90*u);
            leaf2.cubicTo(14*u, 88*u, 9*u, 79*u, 10*u, 71*u);
            leaf2.cubicTo(19*u, 73*u, 24*u, 81*u, 24*u, 90*u);
            leaf2.close(); c.drawPath(leaf2, p);
            android.graphics.Path leaf3 = new android.graphics.Path();
            leaf3.moveTo(76*u, 90*u);
            leaf3.cubicTo(86*u, 88*u, 91*u, 79*u, 90*u, 71*u);
            leaf3.cubicTo(81*u, 73*u, 76*u, 81*u, 76*u, 90*u);
            leaf3.close(); c.drawPath(leaf3, p);
        } else if (type == 11) {
            // 理财（通用金币堆，自绘非任何 APP Logo）
            p.setColor(Color.rgb(201, 150, 46));
            c.drawOval(new android.graphics.RectF(18*u, 62*u, 82*u, 82*u), p);
            p.setColor(Color.rgb(232, 197, 120));
            c.drawOval(new android.graphics.RectF(18*u, 56*u, 82*u, 76*u), p);
            p.setColor(Color.rgb(201, 150, 46));
            c.drawCircle(50*u, 38*u, 24*u, p);
            p.setColor(Color.rgb(242, 193, 78));
            c.drawCircle(50*u, 38*u, 18*u, p);
            p.setColor(Color.rgb(140, 32, 48));
            p.setTextSize(24*u); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("serif", Typeface.BOLD));
            c.drawText("¥", 50*u, 47*u, p);
        } else if (type == 12) {
            // 财富生长（通用芽苗+金币，自绘）
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4.5f*u);
            p.setColor(Color.rgb(64, 110, 58)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(50*u, 58*u, 50*u, 34*u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(96, 150, 84));
            android.graphics.Path leafL = new android.graphics.Path();
            leafL.moveTo(50*u, 38*u);
            leafL.cubicTo(38*u, 22*u, 22*u, 18*u, 12*u, 22*u);
            leafL.cubicTo(16*u, 36*u, 32*u, 44*u, 50*u, 42*u);
            leafL.close(); c.drawPath(leafL, p);
            android.graphics.Path leafR = new android.graphics.Path();
            leafR.moveTo(50*u, 34*u);
            leafR.cubicTo(60*u, 16*u, 76*u, 10*u, 88*u, 14*u);
            leafR.cubicTo(86*u, 30*u, 68*u, 40*u, 50*u, 38*u);
            leafR.close(); c.drawPath(leafR, p);
            p.setColor(Color.rgb(201, 150, 46));
            c.drawCircle(50*u, 72*u, 20*u, p);
            p.setColor(Color.rgb(242, 193, 78));
            c.drawCircle(50*u, 72*u, 15*u, p);
            p.setColor(Color.rgb(140, 32, 48));
            p.setTextSize(20*u); p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.create("serif", Typeface.BOLD));
            c.drawText("¥", 50*u, 79*u, p);
        } else if (type == 13) {
            // 雪球（通用雪球+走势线，自绘）
            p.setColor(Color.rgb(214, 232, 240));
            c.drawCircle(50*u, 54*u, 34*u, p);
            p.setColor(Color.rgb(255, 253, 247));
            c.drawCircle(50*u, 50*u, 30*u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4.5f*u);
            p.setColor(Color.rgb(198, 34, 46)); p.setStrokeCap(Paint.Cap.ROUND);
            android.graphics.Path up = new android.graphics.Path();
            up.moveTo(30*u, 64*u); up.lineTo(44*u, 50*u);
            up.lineTo(54*u, 58*u); up.lineTo(70*u, 38*u);
            c.drawPath(up, p);
            p.setStyle(Paint.Style.FILL);
            android.graphics.Path arrow2 = new android.graphics.Path();
            arrow2.moveTo(71*u, 30*u); arrow2.lineTo(74*u, 43*u); arrow2.lineTo(62*u, 39*u);
            arrow2.close(); c.drawPath(arrow2, p);
            p.setColor(Color.rgb(140, 180, 205));
            c.drawCircle(24*u, 22*u, 4*u, p);
            c.drawCircle(80*u, 18*u, 5*u, p);
            c.drawCircle(88*u, 36*u, 3.5f*u, p);
        } else if (type == 14) {
            // 行情（通用 K 线蜡烛，自绘）
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.5f*u);
            p.setColor(Color.rgb(122, 102, 82)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(14*u, 86*u, 88*u, 86*u, p);
            c.drawLine(26*u, 22*u, 26*u, 72*u, p);
            c.drawLine(50*u, 14*u, 50*u, 62*u, p);
            c.drawLine(74*u, 30*u, 74*u, 78*u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(198, 34, 46));
            c.drawRoundRect(new android.graphics.RectF(17*u, 34*u, 35*u, 60*u), 3*u, 3*u, p);
            c.drawRoundRect(new android.graphics.RectF(65*u, 42*u, 83*u, 68*u), 3*u, 3*u, p);
            p.setColor(Color.rgb(64, 140, 84));
            c.drawRoundRect(new android.graphics.RectF(41*u, 26*u, 59*u, 50*u), 3*u, 3*u, p);
        } else if (type == 15) {
            // 东方日出（通用旭日+上升线，自绘）
            p.setColor(Color.rgb(242, 193, 78));
            c.drawArc(new android.graphics.RectF(24*u, 26*u, 76*u, 78*u), 180, 180, true, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4.5f*u);
            p.setColor(Color.rgb(201, 120, 40)); p.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(50*u, 8*u, 50*u, 18*u, p);
            c.drawLine(20*u, 20*u, 27*u, 28*u, p);
            c.drawLine(80*u, 20*u, 73*u, 28*u, p);
            p.setColor(Color.rgb(140, 32, 48));
            c.drawLine(10*u, 66*u, 90*u, 66*u, p);
            p.setColor(Color.rgb(198, 34, 46));
            android.graphics.Path rise = new android.graphics.Path();
            rise.moveTo(16*u, 84*u); rise.lineTo(38*u, 74*u);
            rise.lineTo(54*u, 80*u); rise.lineTo(84*u, 60*u);
            c.drawPath(rise, p);
            p.setStyle(Paint.Style.FILL);
            android.graphics.Path arrow3 = new android.graphics.Path();
            arrow3.moveTo(86*u, 52*u); arrow3.lineTo(87*u, 65*u); arrow3.lineTo(75*u, 61*u);
            arrow3.close(); c.drawPath(arrow3, p);
        } else if (type == 10) {
            // 漫画：分格画框 + 对话气泡（自绘，不用任何 APP 的 Logo 素材）
            p.setColor(Color.rgb(140, 32, 48));
            c.drawRoundRect(new android.graphics.RectF(12*u, 16*u, 88*u, 84*u), 8*u, 8*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawRoundRect(new android.graphics.RectF(18*u, 22*u, 55*u, 52*u), 4*u, 4*u, p);
            c.drawRoundRect(new android.graphics.RectF(60*u, 22*u, 82*u, 52*u), 4*u, 4*u, p);
            c.drawRoundRect(new android.graphics.RectF(18*u, 57*u, 82*u, 78*u), 4*u, 4*u, p);
            // 左格：太阳与山
            p.setColor(Color.rgb(242, 193, 78));
            c.drawCircle(30*u, 32*u, 6*u, p);
            p.setColor(Color.rgb(96, 150, 84));
            android.graphics.Path hill = new android.graphics.Path();
            hill.moveTo(20*u, 50*u); hill.lineTo(34*u, 36*u);
            hill.lineTo(44*u, 46*u); hill.lineTo(50*u, 40*u); hill.lineTo(54*u, 50*u);
            hill.close(); c.drawPath(hill, p);
            // 右格：人物头
            p.setColor(Color.rgb(242, 194, 190));
            c.drawCircle(71*u, 36*u, 8*u, p);
            p.setColor(Color.rgb(43, 33, 24));
            c.drawCircle(68*u, 35*u, 1.8f*u, p);
            c.drawCircle(74*u, 35*u, 1.8f*u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f*u);
            p.setStrokeCap(Paint.Cap.ROUND);
            android.graphics.Path smile = new android.graphics.Path();
            smile.moveTo(67*u, 40*u); smile.quadTo(71*u, 44*u, 75*u, 40*u);
            c.drawPath(smile, p);
            // 下格：对话气泡
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(198, 34, 46));
            c.drawRoundRect(new android.graphics.RectF(30*u, 61*u, 66*u, 74*u), 6*u, 6*u, p);
            android.graphics.Path tail2 = new android.graphics.Path();
            tail2.moveTo(38*u, 73*u); tail2.lineTo(34*u, 80*u); tail2.lineTo(46*u, 74*u);
            tail2.close(); c.drawPath(tail2, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawCircle(40*u, 67.5f*u, 2.6f*u, p);
            c.drawCircle(48*u, 67.5f*u, 2.6f*u, p);
            c.drawCircle(56*u, 67.5f*u, 2.6f*u, p);
        } else if (type == 20) {
            // 写小说：稿纸 + 毛笔（自绘，与比价/健康同画风）
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(232, 197, 120));
            c.drawRoundRect(new android.graphics.RectF(16*u, 12*u, 72*u, 88*u), 8*u, 8*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawRoundRect(new android.graphics.RectF(20*u, 16*u, 68*u, 84*u), 5*u, 5*u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.4f*u); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Color.rgb(201, 150, 46));
            c.drawLine(27*u, 30*u, 58*u, 30*u, p);
            c.drawLine(27*u, 42*u, 58*u, 42*u, p);
            c.drawLine(27*u, 54*u, 48*u, 54*u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(198, 34, 46));
            c.drawRoundRect(new android.graphics.RectF(26*u, 64*u, 38*u, 76*u), 2*u, 2*u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(7f*u); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Color.rgb(140, 32, 48));
            c.drawLine(66*u, 72*u, 86*u, 34*u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(43, 33, 24));
            android.graphics.Path brushTip = new android.graphics.Path();
            brushTip.moveTo(60*u, 79*u); brushTip.lineTo(71*u, 68*u); brushTip.lineTo(68*u, 80*u);
            brushTip.close(); c.drawPath(brushTip, p);
        } else if (type == 21) {
            // AI漫画：漫画分格页 + 对白气泡（自绘）
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(232, 197, 120));
            c.drawRoundRect(new android.graphics.RectF(14*u, 12*u, 86*u, 88*u), 8*u, 8*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawRoundRect(new android.graphics.RectF(19*u, 17*u, 81*u, 83*u), 4*u, 4*u, p);
            // 左上格
            p.setColor(Color.rgb(246, 222, 190));
            c.drawRect(24*u, 22*u, 49*u, 46*u, p);
            // 右上格：小脸
            p.setColor(Color.rgb(250, 228, 214));
            c.drawRect(53*u, 22*u, 76*u, 46*u, p);
            p.setColor(Color.rgb(242, 190, 168));
            c.drawCircle(64*u, 36*u, 7.5f*u, p);
            p.setColor(Color.rgb(43, 33, 24));
            c.drawCircle(61.5f*u, 35*u, 1.5f*u, p);
            c.drawCircle(66.5f*u, 35*u, 1.5f*u, p);
            // 下格
            p.setColor(Color.rgb(236, 234, 214));
            c.drawRect(24*u, 50*u, 76*u, 78*u, p);
            // 分格线
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.4f*u);
            p.setColor(Color.rgb(140, 32, 48));
            c.drawRect(24*u, 22*u, 49*u, 46*u, p);
            c.drawRect(53*u, 22*u, 76*u, 46*u, p);
            c.drawRect(24*u, 50*u, 76*u, 78*u, p);
            // 气泡
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(198, 34, 46));
            c.drawRoundRect(new android.graphics.RectF(32*u, 56*u, 62*u, 68*u), 5*u, 5*u, p);
            android.graphics.Path tail3 = new android.graphics.Path();
            tail3.moveTo(40*u, 66*u); tail3.lineTo(36*u, 73*u); tail3.lineTo(47*u, 67*u);
            tail3.close(); c.drawPath(tail3, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawCircle(39*u, 62*u, 2.2f*u, p);
            c.drawCircle(47*u, 62*u, 2.2f*u, p);
            c.drawCircle(55*u, 62*u, 2.2f*u, p);
        } else if (type == 22) {
            // AI出图：相片画框（山 + 落日）+ AI 星光（自绘）
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(232, 197, 120));
            c.drawRoundRect(new android.graphics.RectF(12*u, 20*u, 88*u, 84*u), 8*u, 8*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawRoundRect(new android.graphics.RectF(17*u, 25*u, 83*u, 79*u), 4*u, 4*u, p);
            // 天空
            p.setColor(Color.rgb(214, 230, 236));
            c.drawRect(20*u, 28*u, 80*u, 62*u, p);
            // 太阳
            p.setColor(Color.rgb(201, 150, 46));
            c.drawCircle(68*u, 38*u, 6*u, p);
            // 山
            p.setColor(Color.rgb(140, 32, 48));
            android.graphics.Path hill2 = new android.graphics.Path();
            hill2.moveTo(20*u, 76*u); hill2.lineTo(38*u, 46*u); hill2.lineTo(50*u, 62*u);
            hill2.lineTo(60*u, 52*u); hill2.lineTo(80*u, 76*u); hill2.close();
            c.drawPath(hill2, p);
            p.setColor(Color.rgb(201, 150, 46));
            android.graphics.Path hill3 = new android.graphics.Path();
            hill3.moveTo(20*u, 76*u); hill3.lineTo(30*u, 64*u); hill3.lineTo(44*u, 76*u); hill3.close();
            c.drawPath(hill3, p);
            // 星光
            p.setColor(Color.rgb(232, 197, 120));
            star(c, 82*u, 20*u, 9*u);
            star(c, 70*u, 16*u, 5*u);
            // 画框边
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.4f*u);
            p.setColor(Color.rgb(201, 150, 46));
            c.drawRoundRect(new android.graphics.RectF(17*u, 25*u, 83*u, 79*u), 4*u, 4*u, p);
        } else if (type == 16) {
            // AI读书：自绘笔记本 + 星光（纸色酒红体系，不用 Google Logo 素材）
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(140, 32, 48));
            c.drawRoundRect(new android.graphics.RectF(22*u, 14*u, 78*u, 86*u), 8*u, 8*u, p);
            p.setColor(Color.rgb(255, 248, 236));
            c.drawRoundRect(new android.graphics.RectF(30*u, 20*u, 72*u, 80*u), 4*u, 4*u, p);
            p.setColor(Color.rgb(201, 150, 46));
            c.drawRect(30*u, 20*u, 35*u, 80*u, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3.2f*u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(Color.rgb(140, 32, 48));
            c.drawLine(42*u, 36*u, 64*u, 36*u, p);
            c.drawLine(42*u, 48*u, 64*u, 48*u, p);
            c.drawLine(42*u, 60*u, 56*u, 60*u, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(242, 193, 78));
            star(c, 76*u, 22*u, 11*u);
            star(c, 64*u, 72*u, 6*u);
        } else {
            // 涟漪
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3f*u);
            p.setColor(Color.argb(120, 201, 150, 46));
            c.drawCircle(50*u, 52*u, 38*u, p);
            p.setColor(Color.argb(80, 201, 150, 46));
            c.drawCircle(50*u, 52*u, 46*u, p);
            // 心形
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(198, 34, 46));
            android.graphics.Path heart = new android.graphics.Path();
            heart.moveTo(50*u, 76*u);
            heart.cubicTo(22*u, 56*u, 28*u, 30*u, 42*u, 30*u);
            heart.cubicTo(47*u, 30*u, 50*u, 34*u, 50*u, 38*u);
            heart.cubicTo(50*u, 34*u, 53*u, 30*u, 58*u, 30*u);
            heart.cubicTo(72*u, 30*u, 78*u, 56*u, 50*u, 76*u);
            c.drawPath(heart, p);
            p.setColor(Color.rgb(232, 197, 120));
            star(c, 82*u, 18*u, 6*u); star(c, 16*u, 24*u, 5*u);
        }
    }
    private void star(Canvas c, float cx, float cy, float r) {
        android.graphics.Path s = new android.graphics.Path();
        s.moveTo(cx, cy - r); s.lineTo(cx + r*0.28f, cy - r*0.28f);
        s.lineTo(cx + r, cy); s.lineTo(cx + r*0.28f, cy + r*0.28f);
        s.lineTo(cx, cy + r); s.lineTo(cx - r*0.28f, cy + r*0.28f);
        s.lineTo(cx - r, cy); s.lineTo(cx - r*0.28f, cy - r*0.28f);
        s.close(); c.drawPath(s, p);
    }
}
