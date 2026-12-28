package com.destan.trafficengine.item;

import static com.destan.trafficengine.item.RoadStrokeGeometry.DASH_LENGTH;
import static com.destan.trafficengine.item.RoadStrokeGeometry.DEFAULT_DASH_GAP;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.destan.trafficengine.item.RoadPaintPlan.Cell;
import com.destan.trafficengine.item.RoadStrokeGeometry.Point;

/** Bounded paths are tessellated once, then rendered with the existing static road mesh. */
public final class RoadCurveGeometry {
    public static final int STRAIGHT = 0, CURVE = 1, ROUNDABOUT = 2;
    private static final int MAX_SEGMENTS = 4096;
    private static final double ROUND_TANGENT = 4*(Math.sqrt(2)-1);
    private static final double JOIN_BLEND_LENGTH = 4;
    record Port(double coordinate, double width, double reach) {}
    public record End(int dx, int dz, double reach, Port[] ports) {}
    private record Path(List<Point> points, int y, boolean closed, boolean aligned, End start, End end) {}
    private record Joint(double nx, double nz) {}
    private record Lane(Point[] left, Point[] right, double[] distance) {}
    private RoadCurveGeometry() {}

    /** One sampled/aligned path shared by the painted dashes and their solid undo/clearing coverage. */
    public static final class Prepared {
        private final Path path;
        private Prepared(Path path) {this.path=path;}
    }

    public static Prepared prepare(List<Cell> clicks,int shape,RoadEdgeAlignment.Surface road) {
        return prepare(clicks, shape, road, null, null);
    }

    static Prepared prepare(List<Cell> clicks, int shape, RoadEdgeAlignment.Surface road, End start, End end) {
        Path selected=path(clicks,shape,start,end);
        if(selected==null)return new Prepared(null);
        List<Point> aligned=RoadEdgeAlignment.align(selected.points,selected.closed,clicks,road,selected.start != null,selected.end != null);
        return new Prepared(new Path(aligned,selected.y,selected.closed,aligned!=selected.points,selected.start,selected.end));
    }

    public static Map<Cell,float[]> between(Prepared prepared,int width,int style,int dashGap,int spacing) {
        return markings(prepared,width,style,dashGap,spacing,false).sides();
    }

    static RoadPaintPlan.Markings markings(Prepared prepared,int width,int style,int dashGap,int spacing,boolean yellowCenter) {
        return generate(prepared==null?null:prepared.path,width,style,dashGap,0,RoadStrokeGeometry.lineWidth(style),0.1875,
                RoadPaintPlan.normalizeCurveSpacing(spacing),yellowCenter);
    }

    /** Also accepts the former four-point Junction setting saved as 3. */
    public static int normalize(int shape) { return Math.max(STRAIGHT,Math.min(ROUNDABOUT,shape)); }

    public static int pointCount(int shape) {
        return switch (shape) { case CURVE -> 3; case ROUNDABOUT -> 4; default -> 0; };
    }

    public static Map<Cell,float[]> between(List<Cell> points, int shape, int width, int style, int dashGap, int position) {
        return generate(points,shape,width,style,dashGap,position,RoadStrokeGeometry.lineWidth(style),0.1875);
    }

    /** Preserve the 2:4-pixel pattern proportions at the small path-preview scale. */
    public static Map<Cell,float[]> preview(List<Cell> points, int shape, int style, int dashGap, int position) {
        return preview(points,shape,1,style,dashGap,position,RoadPaintPlan.LINE_SPACING);
    }
    public static Map<Cell,float[]> preview(List<Cell> points,int shape,int width,int style,int dashGap,int position,int spacing) {
        return previewMarkings(points,shape,width,style,dashGap,spacing,false).sides();
    }

    public static RoadPaintPlan.Markings previewMarkings(List<Cell> points,int shape,int width,int style,
            int dashGap,int spacing,boolean yellowCenter) {
        return generate(path(points,shape),width,style,dashGap,0,style==0?0.16:0.28,0.15,
                RoadPaintPlan.normalizeCurveSpacing(spacing) * 0.30,yellowCenter);
    }

    private static Map<Cell,float[]> generate(List<Cell> cells,int shape,int width,int style,int dashGap,int position,
            double thickness,double bandOffset) {
        return generate(path(cells,shape),width,style,dashGap,position,thickness,bandOffset);
    }

    private static Map<Cell,float[]> generate(Path path,int width,int style,int dashGap,int position,
            double thickness,double bandOffset) {
        return generate(path,width,style,dashGap,position,thickness,bandOffset,RoadPaintPlan.LINE_SPACING,false).sides();
    }
    private static RoadPaintPlan.Markings generate(Path path,int width,int style,int dashGap,int position,
            double thickness,double bandOffset,double spacing,boolean yellowCenter) {
        if(path==null || width<1 || width>RoadPaintPlan.MAX_WIDTH || style<0 || style>3 || position<0 || position>2) return RoadPaintPlan.Markings.EMPTY;
        // Curve and roundabout clicks define the center of the entire painted layout.
        double extent=RoadPaintPlan.rowOffset(width-1,width,spacing)+(style==2?bandOffset:0)+thickness/2;
        extent = Math.max(extent, Math.max(endExtent(path.start), endExtent(path.end)));
        Joint[] joints=joints(path,extent);
        if(joints==null) return RoadPaintPlan.Markings.EMPTY;
        Map<Cell,List<Float>> pieces=new LinkedHashMap<>();
        Map<Cell,List<Float>> center = yellowCenter && RoadPaintPlan.hasCenterRow(width) ? new LinkedHashMap<>() : null;
        double[] bands=style==2?new double[]{-bandOffset,bandOffset}:new double[]{0};
        double[] guideDistance = null;
        if (path.start != null || path.end != null) {
            guideDistance = new double[path.points.size()];
            for (int i = 1; i < guideDistance.length; i++)
                guideDistance[i] = guideDistance[i-1] + distance(path.points.get(i-1), path.points.get(i));
        }
        for(int row=0;row<width;row++) for(int band=0;band<bands.length;band++) {
            var rowPieces = center != null && row == width / 2 ? center : pieces;
            double offset = RoadPaintPlan.rowOffset(row,width,spacing) + bands[band];
            Lane strip=lane(path,joints,offset,thickness,guideDistance,row*bands.length+band);
            double length=strip.distance[strip.distance.length-1];
            if(style==1) {
                int gap=dashGap==4?4:DEFAULT_DASH_GAP;
                if(path.closed) {
                    // Fit whole dashes around each lane. The seam gets the same gap as every other dash.
                    int count=(int)Math.floor(length/(DASH_LENGTH+gap));
                    if(count<1) return RoadPaintPlan.Markings.EMPTY;
                    double period=length/count;
                    for(int i=0;i<count;i++)
                        if(!append(rowPieces,path.y,strip,i*period,i*period+DASH_LENGTH)) return RoadPaintPlan.Markings.EMPTY;
                } else if (!openDashes(rowPieces, path, strip, length, gap)) {
                    return RoadPaintPlan.Markings.EMPTY;
                }
            } else if(!append(rowPieces,path.y,strip,0,length)) return RoadPaintPlan.Markings.EMPTY;
        }
        return new RoadPaintPlan.Markings(RoadStrokeGeometry.pack(pieces), center == null ? Map.of() : RoadStrokeGeometry.pack(center));
    }

    private static Path path(List<Cell> cells,int shape) {
        return path(cells,shape,null,null);
    }

    private static Path path(List<Cell> cells,int shape,End start,End end) {
        if(cells.size()!=pointCount(shape) || cells.isEmpty()) return null;
        Cell first=cells.get(0);
        List<Point> selected=new ArrayList<>(cells.size());
        for(int i=0;i<cells.size();i++) {
            Cell cell=cells.get(i);
            if(cell.y()!=first.y() || Math.max(Math.abs((long)cell.x()-first.x()),Math.abs((long)cell.z()-first.z()))>RoadPaintPlan.MAX_DISTANCE)
                return null;
            for(int j=0;j<i;j++) if(cell.equals(cells.get(j))) return null;
            selected.add(new Point((long)cell.x()-first.x(),(long)cell.z()-first.z()));
        }
        List<Point> points=new ArrayList<>();
        boolean closed=shape!=CURVE;
        if (closed) {
            if (!convex(selected)) return null;
            start = end = null;
        } else {
            if (start != null) selected.set(0, seam(selected.get(0),start));
            int last = selected.size()-1;
            if (end != null) selected.set(last, seam(selected.get(last),end));
        }
        int count=selected.size(),sections=closed?count:count-1;
        points.add(selected.get(0));
        for(int i=0;i<sections;i++) {
            Point a=selected.get(i),b=selected.get((i+1)%count);
            Point before=i==0&&!closed?mirror(b,a):selected.get((i+count-1)%count);
            Point after=i+2==count&&!closed?mirror(a,b):selected.get((i+2)%count);
            if(!spline(points,before,a,b,after,closed?ROUND_TANGENT:1,i==0?start:null,i==sections-1?end:null)) return null;
        }
        if(!closed) {
            // Square ends reach the clicked block edges and join straight markings cleanly.
            Point a=points.get(0),b=points.get(1),last=points.get(points.size()-1),before=points.get(points.size()-2);
            if (start == null) points.add(0,extend(a,b,0.5));
            if (end == null) points.add(extend(last,before,0.5));
        }
        double total=0;
        for(int i=1;i<points.size();i++) total+=distance(points.get(i-1),points.get(i));
        if(!Double.isFinite(total) || total<1 || total>RoadPaintPlan.MAX_DISTANCE*4 || points.size()>MAX_SEGMENTS+1) return null;
        double ox=first.x()+0.5,oz=first.z()+0.5;
        for(int i=0;i<points.size();i++) {
            Point p=points.get(i);points.set(i,new Point(p.x()+ox,p.z()+oz));
        }
        return new Path(points,first.y(),closed,false,start,end);
    }

    private static Point seam(Point cell, End end) {
        return new Point(cell.x() + end.dx * end.reach, cell.z() + end.dz * end.reach);
    }

    private static boolean convex(List<Point> points) {
        double sign=0;
        for(int i=0;i<points.size();i++) {
            Point a=points.get(i),b=points.get((i+1)%points.size()),c=points.get((i+2)%points.size());
            double cross=(b.x()-a.x())*(c.z()-b.z())-(b.z()-a.z())*(c.x()-b.x());
            if(Math.abs(cross)<1e-8 || sign!=0 && Math.signum(cross)!=sign) return false;
            sign=Math.signum(cross);
        }
        return true;
    }

    private static Point mirror(Point p,Point about) { return new Point(2*about.x()-p.x(),2*about.z()-p.z()); }
    private static Point extend(Point from,Point toward,double length) {
        double d=distance(from,toward);
        return new Point(from.x()+(from.x()-toward.x())*length/d,from.z()+(from.z()-toward.z())*length/d);
    }
    private static double distance(Point a,Point b) { return Math.hypot(b.x()-a.x(),b.z()-a.z()); }

    /** Centripetal Catmull-Rom passes through clicks without circular major arcs or uneven-spacing cusps. */
    private static boolean spline(List<Point> output,Point p0,Point p1,Point p2,Point p3,double strength,End start,End end) {
        double a=Math.sqrt(distance(p0,p1)),b=Math.sqrt(distance(p1,p2)),c=Math.sqrt(distance(p2,p3));
        if(Math.min(a,Math.min(b,c))<1e-8) return false;
        double mx=b*((p1.x()-p0.x())/a-(p2.x()-p0.x())/(a+b)+(p2.x()-p1.x())/b);
        double mz=b*((p1.z()-p0.z())/a-(p2.z()-p0.z())/(a+b)+(p2.z()-p1.z())/b);
        double nx=b*((p2.x()-p1.x())/b-(p3.x()-p1.x())/(b+c)+(p3.x()-p2.x())/c);
        double nz=b*((p2.z()-p1.z())/b-(p3.z()-p1.z())/(b+c)+(p3.z()-p2.z())/c);
        // Quarter-circle tangents keep a centered four-point loop from pinching inward between clicks.
        mx*=strength;mz*=strength;nx*=strength;nz*=strength;
        double length = distance(p1,p2);
        if (start != null) { mx = -start.dx * length; mz = -start.dz * length; }
        if (end != null) { nx = end.dx * length; nz = end.dz * length; }
        double bound=(Math.hypot(mx,mz)+Math.hypot(nx,nz))/3
            +Math.hypot(p2.x()-p1.x()-(mx+nx)/3,p2.z()-p1.z()-(mz+nz)/3);
        int steps=Math.max(4,(int)Math.ceil(bound/0.5));
        if(output.size()+steps>MAX_SEGMENTS+1) return false;
        for(int i=1;i<=steps;i++) {
            if(i==steps) {output.add(p2);continue;}
            double t=(double)i/steps,t2=t*t,t3=t2*t;
            output.add(new Point((2*t3-3*t2+1)*p1.x()+(t3-2*t2+t)*mx+(-2*t3+3*t2)*p2.x()+(t3-t2)*nx,
                (2*t3-3*t2+1)*p1.z()+(t3-2*t2+t)*mz+(-2*t3+3*t2)*p2.z()+(t3-t2)*nz));
        }
        return true;
    }

    private static Joint[] joints(Path path,double extent) {
        int count=path.points.size(),unique=path.closed?count-1:count;
        Joint[] result=new Joint[count];
        double[] distances=new double[count];
        if(path.aligned)for(int i=1;i<count;i++)distances[i]=distances[i-1]+distance(path.points.get(i-1),path.points.get(i));
        for(int i=0;i<unique;i++) {
            End seam = i == 0 ? path.start : i == unique - 1 ? path.end : null;
            if (seam != null) {
                int direction = i == 0 ? -1 : 1;
                result[i] = new Joint(-seam.dz * direction, seam.dx * direction);
                continue;
            }
            Point p=path.points.get(i);
            int beforeIndex=path.closed?(i+unique-1)%unique:Math.max(0,i-1);
            int afterIndex=path.closed?(i+1)%unique:Math.min(unique-1,i+1);
            if(path.aligned) {
                // Block-sized curb steps must not turn into tight zigzags in the parallel stripes.
                beforeIndex=tangentIndex(path,distances,unique,i,-1);
                afterIndex=tangentIndex(path,distances,unique,i,1);
            }
            Point before=path.points.get(beforeIndex),after=path.points.get(afterIndex);
            double ax=p.x()-before.x(),az=p.z()-before.z(),bx=after.x()-p.x(),bz=after.z()-p.z();
            double al=Math.hypot(ax,az),bl=Math.hypot(bx,bz);
            if(al<1e-8) {ax=bx;az=bz;al=bl;}
            if(bl<1e-8) {bx=ax;bz=az;bl=al;}
            if(Math.min(al,bl)<1e-8) return null;
            double nx=-az/al-bz/bl,nz=ax/al+bx/bl,normal=Math.hypot(nx,nz);
            if(normal<1e-8) return null;
            nx/=normal;nz/=normal;
            double cosine=nx*(-bz/bl)+nz*(bx/bl);
            if(cosine<0.2) return null;
            double cross=Math.abs(ax*bz-az*bx);
            if(cross>1e-8 && al*bl*Math.hypot(ax+bx,az+bz)/(2*cross)<=extent+0.05) return null;
            result[i]=new Joint(nx/cosine,nz/cosine);
        }
        if(path.closed) result[count-1]=result[0];
        return result;
    }

    private static int tangentIndex(Path path,double[] distance,int count,int start,int direction) {
        int index=start;
        for(int step=1;step<=count/2;step++) {
            int next=start+step*direction;
            if(!path.closed && (next<0 || next>=count))break;
            index=(next+count)%count;
            double gap=Math.abs(distance[index]-distance[start]);
            if(path.closed)gap=Math.min(gap,distance[count]-gap);
            if(gap>=2)break;
        }
        return index;
    }

    private static double endExtent(End end) {
        double extent = 0;
        if (end != null) {
            for (Port port : end.ports) if (port != null)
                extent = Math.max(extent, Math.abs(port.coordinate - .5) + port.width * .5);
        }
        return extent;
    }

    private static Port lanePort(End end, int stripe, int sign) {
        if (end == null) return null;
        return end.ports[sign > 0 ? stripe : end.ports.length - 1 - stripe];
    }

    static double influence(double distance) {
        double t = Math.min(1, distance / JOIN_BLEND_LENGTH);
        return 1 - t * t * (3 - 2 * t);
    }

    private static Lane lane(Path path, Joint[] joints, double offset, double width, double[] guideDistance, int stripe) {
        int count=path.points.size();
        int startSign = path.start == null ? 1 : path.start.dz != 0 ? path.start.dz : -path.start.dx;
        int endSign = path.end == null ? 1 : path.end.dz != 0 ? -path.end.dz : path.end.dx;
        Port startPort = lanePort(path.start, stripe, startSign), endPort = lanePort(path.end, stripe, endSign);
        double extraStart = startPort == null ? 0 : startPort.reach - path.start.reach;
        double extraEnd = endPort == null ? 0 : endPort.reach - path.end.reach;
        int first = extraStart > 0 ? 1 : 0;
        int last = first + count - 1;
        int samples = last + (extraEnd > 0 ? 2 : 1);
        Point[] left = new Point[samples], right = new Point[samples];
        double[] lengths = new double[samples];
        double startShift = startPort == null ? 0 : (startPort.coordinate - .5) * startSign - offset;
        double endShift = endPort == null ? 0 : (endPort.coordinate - .5) * endSign - offset;
        double routeLength = guideDistance == null ? 0 : guideDistance[count-1];
        for(int i=0;i<count;i++) {
            Point p=path.points.get(i);Joint normal=joints[i];
            double bandOffset = offset, bandWidth = width;
            if (startPort != null || endPort != null) {
                double fromStart = startPort == null ? 0 : influence(guideDistance[i]);
                double fromEnd = endPort == null ? 0 : influence(routeLength - guideDistance[i]);
                if (fromStart + fromEnd > 1) {
                    // In a very short bend, keep each end exactly on its own stencil.
                    double fraction = guideDistance[i] / routeLength;
                    fromStart = 1 - fraction;
                    fromEnd = fraction;
                }
                bandOffset += startShift * fromStart + endShift * fromEnd;
                if (startPort != null) bandWidth += (startPort.width - width) * fromStart;
                if (endPort != null) bandWidth += (endPort.width - width) * fromEnd;
            }
            left[first+i] = new Point(p.x()+normal.nx*(bandOffset+bandWidth/2),p.z()+normal.nz*(bandOffset+bandWidth/2));
            right[first+i] = new Point(p.x()+normal.nx*(bandOffset-bandWidth/2),p.z()+normal.nz*(bandOffset-bandWidth/2));
        }
        // A matched stripe may continue another block or two beyond the other lanes.
        if (extraStart > 0) {
            left[0] = extendStripe(left[first], path.start, extraStart);
            right[0] = extendStripe(right[first], path.start, extraStart);
        }
        if (extraEnd > 0) {
            left[last+1] = extendStripe(left[last], path.end, extraEnd);
            right[last+1] = extendStripe(right[last], path.end, extraEnd);
        }
        for (int i = 1; i < samples; i++) {
            double dx = (left[i].x() - left[i-1].x() + right[i].x() - right[i-1].x()) * .5;
            double dz = (left[i].z() - left[i-1].z() + right[i].z() - right[i-1].z()) * .5;
            lengths[i] = lengths[i-1] + Math.hypot(dx, dz);
        }
        return new Lane(left,right,lengths);
    }

    private static Point extendStripe(Point point, End end, double amount) {
        return new Point(point.x() + end.dx * amount, point.z() + end.dz * amount);
    }

    private static boolean openDashes(Map<Cell,List<Float>> output, Path path, Lane strip, double length, int gap) {
        if (path.end == null) {
            for (double from = 0; from + DASH_LENGTH <= length + 1e-8; from += DASH_LENGTH + gap)
                if (!append(output, path.y, strip, from, from + DASH_LENGTH)) return false;
        } else if (path.start == null) {
            for (double to = length; to > 1e-8; to -= DASH_LENGTH + gap)
                if (!append(output, path.y, strip, Math.max(0, to - DASH_LENGTH), to)) return false;
        } else if (length <= 4) {
            return append(output, path.y, strip, 0, length);
        } else {
            int count = Math.max(2, (int)((length + gap) / (DASH_LENGTH + gap)));
            double step = (length - DASH_LENGTH) / (count - 1);
            for (int i = 0; i < count; i++)
                if (!append(output, path.y, strip, i * step, i * step + DASH_LENGTH)) return false;
        }
        return true;
    }

    private static Point lerp(Point a,Point b,double t) { return new Point(a.x()+(b.x()-a.x())*t,a.z()+(b.z()-a.z())*t); }
    private static boolean append(Map<Cell,List<Float>> output,int y,Lane lane,double from,double to) {
        int index=java.util.Arrays.binarySearch(lane.distance,from);
        if(index<0) index=-index-2;
        index=Math.max(0,Math.min(lane.distance.length-2,index));
        for(int i=index;i<lane.distance.length-1 && lane.distance[i]<to-1e-9;i++) {
            double start=Math.max(from,lane.distance[i]),end=Math.min(to,lane.distance[i+1]);
            double length=lane.distance[i+1]-lane.distance[i];
            if(end-start<1e-9 || length<1e-9) continue;
            double a=(start-lane.distance[i])/length,b=(end-lane.distance[i])/length;
            if(!RoadStrokeGeometry.appendPolygon(output,y,List.of(lerp(lane.left[i],lane.left[i+1],a),
                    lerp(lane.left[i],lane.left[i+1],b),lerp(lane.right[i],lane.right[i+1],b),lerp(lane.right[i],lane.right[i+1],a)),true)) return false;
        }
        return true;
    }
}
