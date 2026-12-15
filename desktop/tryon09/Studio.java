import com.eth3rain.customtailoring.domain.*;
import com.eth3rain.customtailoring.render3d.*;
import com.sun.net.httpserver.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class Studio {
    static ABTemplate model;
    static byte[] asset(String name) throws Exception {
        try(var stream=Studio.class.getResourceAsStream("/"+name)){return stream.readAllBytes();}
    }
    // 量前后衣片实际弧形下摆，不包括贴边。
    static double edgeLength(List<SomaPart> parts) {
        double cm=0;
        for(var part:parts.stream().filter(p->p.getName().equals("Garment")).limit(2).toList()){
            var points=part.getMesh().getPoints();
            for(int i=3;i<3*SomaShirt.ACROSS;i+=3){
                double sum=0;
                for(int k=0;k<3;k++)sum+=Math.pow(points[i+k]-points[i+k-3],2);
                cm+=Math.sqrt(sum);
            }
        }
        return cm;
    }
    static void serve(HttpExchange x) {
        try(x) {
            try {
                String path=x.getRequestURI().getPath();
                String address="127.0.0.1:"+x.getLocalAddress().getPort();
                if(!address.equals(x.getRequestHeaders().getFirst("Host"))) {x.sendResponseHeaders(403,-1);return;}
                byte[] bytes;
                var headers=x.getResponseHeaders();
                headers.set("Cache-Control","no-store");
                if(path.equals("/sport.glb") && x.getRequestMethod().equals("GET")){bytes=asset("sport.glb");headers.set("Content-Type","model/gltf-binary");}else if(path.equals("/head.glb") && x.getRequestMethod().equals("GET")){
                    headers.set("Content-Type","model/gltf-binary");
                    bytes=asset("studio_head.glb");
                }else if(path.equals("/") && x.getRequestMethod().equals("GET")){
                    headers.set("Content-Type","text/html; charset=utf-8");
                    bytes=asset("fit.html");
                }else if((path.equals("/fit")||path.equals("/command")) && x.getRequestMethod().equals("POST") &&
                        ("http://"+address).equals(x.getRequestHeaders().getFirst("Origin"))){
                    var args=new String(x.getRequestBody().readNBytes(900),StandardCharsets.UTF_8).split(",",25);
                    float[] v=new float[13];
                    int[] min={130,45,45,45,25,0,48,48,24,12,20,0,22};
                    int[] max={210,150,150,150,65,40,220,220,72,78,170,85,90};
                    for(int i=0;i<v.length;i++){
                        float n=Float.parseFloat(args[i]);
                        if(!(n>=min[i] && n<=max[i])) throw new IllegalArgumentException();
                        v[i]=n;
                    }
                    float hem=Float.parseFloat(args[13]);
                    if(!(hem>=30 && hem<=260 && args[15].matches("[0-9a-fA-F]{6}")))throw new IllegalArgumentException();
                    var body=model.fit(new SomaSize(v[0],v[1],v[2],v[3],Sex.FEMALE,v[4]));
                    var category=Look.valueOf(args[17]).getCategory();
                    var lower=new Lower(Bottom.valueOf(args[18]),Float.parseFloat(args[19]),Float.parseFloat(args[20]),Float.parseFloat(args[21]),0xff000000L+Long.parseLong(args[22],16),Fabric.valueOf(args[23]));
                    var cut=new SomaStyle(category,v[11]==0?SleeveType.SLEEVELESS:v[11]<=32?SleeveType.SHORT:SleeveType.LONG,
                        CollarType.valueOf(args[14]),v[10],v[11],v[12],hem,v[5],0xff000000L+Long.parseLong(args[15],16),
                        v[6],v[7],v[8],v[9],v[1]*.31f,v[0]*.124f,Fabric.valueOf(args[16]),category==GarmentCategory.DRESS?null:lower,args[17].equals("TUX"),args[17].equals("BEIGE"));
                    if(path.equals("/command")){
                        var session=new FittingSession(body.getSize(),Look.valueOf(args[17]),v[10],v[11],v[5],cut.getColor(),v[6],v[7],v[8],v[9],v[12],hem,cut.getFabric(),lower);
                        var f=session.command(args[24]);
                        if(f==null)throw new IllegalArgumentException();
                        var l=f.getLower();
                        String result=String.join(",",f.getLook().name(),f.getLength()+"",f.getSleeve()+"",f.getEase()+"",String.format("#%06x",f.getColor()&0xffffffL),f.getFabric().name(),l.getKind().name(),l.getLength()+"",l.getEase()+"",l.getOpening()+"",String.format("#%06x",l.getColor()&0xffffffL),l.getFabric().name());
                        bytes=result.getBytes(StandardCharsets.UTF_8);
                        headers.set("Content-Type","text/plain; charset=utf-8");
                    } else {
                    var run=new ClothRun(true,0f,981f);
                    var parts=SomaGlbKt.somaParts(body,cut,SomaGlbKt.normals(body.getSurface()),run);
                    bytes=SomaGlbKt.somaGlb(parts);
                    var frames=run.getFrames();
                    int size=frames.get(0).length;
                    var packed=java.nio.ByteBuffer.allocate(bytes.length+4*size*frames.size()).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                    packed.put(bytes);
                    var buffer=packed.asFloatBuffer();
                    for(float[] frame:frames)buffer.put(frame);
                    bytes=packed.array();
                    headers.set("Content-Type","application/octet-stream");
                    headers.set("X-Frames",""+frames.size());
                    headers.set("X-Fit",Arrays.toString(body.getMeasurements()));
                    }
                }else{x.sendResponseHeaders(404,-1);return;}
                x.sendResponseHeaders(200,bytes.length);
                x.getResponseBody().write(bytes);
            } catch(Exception e) {e.printStackTrace(); x.sendResponseHeaders(400,-1);}
        }catch(Exception e){e.printStackTrace();}
    }
    public static void main(String[] args) throws Exception {
        model=new ABTemplate(asset("ab-body.bin"));
        HttpServer server;
        try{server=HttpServer.create(new InetSocketAddress("127.0.0.1",18776),0);}
        catch(BindException e){ if(args.length==0)java.awt.Desktop.getDesktop().browse(URI.create("http://127.0.0.1:18776/"));return; }
        server.createContext("/",Studio::serve);
        server.start();
        String url="http://127.0.0.1:"+server.getAddress().getPort()+"/";
        System.out.println(url);
        if(args.length==0) java.awt.Desktop.getDesktop().browse(URI.create(url));
    }
}
