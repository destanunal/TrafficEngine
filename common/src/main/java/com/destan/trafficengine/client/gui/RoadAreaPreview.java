package com.destan.trafficengine.client.gui;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.joml.Matrix4f;
import com.destan.trafficengine.item.RoadAreaGeometry;
import com.destan.trafficengine.item.RoadPaintPlan;
import com.destan.trafficengine.item.RoadPaintPlan.Cell;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;

/** The preview and world use the same clipped polygons, including the border and hatch spacing. */
public final class RoadAreaPreview {
    private RoadAreaPreview() {}
    private static Object measured;
    private static int minX,minZ,maxX,maxZ;
    public static RoadAreaGeometry.Result sample(int shape,int style) {
        List<Cell> corners=switch(shape) {
            case RoadAreaGeometry.TRIANGLE -> List.of(new Cell(0,0,7),new Cell(4,0,0),new Cell(9,0,7));
            case RoadAreaGeometry.QUADRILATERAL -> List.of(new Cell(1,0,0),new Cell(9,0,2),new Cell(7,0,7),new Cell(0,0,5));
            default -> List.of(new Cell(0,0,0),new Cell(9,0,7));
        };
        return RoadAreaGeometry.between(corners,shape,style);
    }
    public static RoadPaintPlan.Markings curveSample(int shape,int width,int style,int dashGap,int spacing,boolean yellowCenter) {
        width=RoadPaintPlan.normalizeWidth(width);
        int radius=2+(int)Math.ceil(RoadPaintPlan.rowOffset(width-1,width,Math.max(1.5,spacing*0.32)));
        int span=8+width/2*3;
        List<Cell> points=switch(shape) {
            case com.destan.trafficengine.item.RoadCurveGeometry.ROUNDABOUT -> List.of(new Cell(-radius,0,0),new Cell(0,0,-radius),new Cell(radius,0,0),new Cell(0,0,radius));
            default -> List.of(new Cell(0,0,span/2),new Cell(span,0,0),new Cell(span*2,0,span/2));
        };
        return com.destan.trafficengine.item.RoadCurveGeometry.previewMarkings(points,shape,width,Math.max(0,style),dashGap,spacing,yellowCenter);
    }

    public static void draw(GuiGraphics g,RoadAreaGeometry.Result sample,int x,int y,int width,int height,int tint) {
        draw(g,sample,sample.geometry(),Map.of(),x,y,width,height,tint);
    }

    public static void draw(GuiGraphics g,RoadPaintPlan.Markings sample,int x,int y,int width,int height,int tint) {
        draw(g,sample,sample.sides(),sample.center(),x,y,width,height,tint);
    }

    private static void draw(GuiGraphics g,Object sample,Map<Cell,float[]> sides,Map<Cell,float[]> center,
            int x,int y,int width,int height,int tint) {
        g.fill(x,y,x+width,y+height,0xFF1C1E20);
        if (sides.isEmpty() && center.isEmpty()) return;
        if (measured!=sample) {
            minX=minZ=Integer.MAX_VALUE;maxX=maxZ=Integer.MIN_VALUE;
            measure(sides.keySet());
            measure(center.keySet());
            measured=sample;
        }
        float scale=Math.min((width-8)/(float)(maxX-minX),(height-8)/(float)(maxZ-minZ));
        float ox=x+(width-(maxX-minX)*scale)/2-minX*scale,oy=y+(height-(maxZ-minZ)*scale)/2-minZ*scale;
        g.flush();
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer=Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        var pose=g.pose().last().pose();
        drawMesh(buffer,pose,sides,ox,oy,scale,tint);
        if (!center.isEmpty()) drawMesh(buffer,pose,center,ox,oy,scale,RoadLinePreview.YELLOW);
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.disableBlend();
    }

    private static void measure(Set<Cell> cells) {
        for (Cell cell : cells) {
            minX=Math.min(minX,cell.x());minZ=Math.min(minZ,cell.z());
            maxX=Math.max(maxX,cell.x()+1);maxZ=Math.max(maxZ,cell.z()+1);
        }
    }

    private static void drawMesh(BufferBuilder buffer,Matrix4f pose,Map<Cell,float[]> geometry,
            float ox,float oy,float scale,int tint) {
        geometry.forEach((cell,vertices)->{
            for(int i=0;i<vertices.length;i+=3)buffer.vertex(pose,ox+(cell.x()+vertices[i])*scale,
                    oy+(cell.z()+vertices[i+2])*scale,0).color(tint).endVertex();
        });
    }
}
