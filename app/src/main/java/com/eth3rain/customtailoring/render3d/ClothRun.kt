package com.eth3rain.customtailoring.render3d

import kotlin.math.*

/**
 * XPBD in cm, seconds and grams. A periodic shell welds both side seams.
 * The yoke and sleeves are kinematic. Only the desktop replay records samples.
 */
internal class ClothRun(val record: Boolean = false, val gust: Float = 0f, val gravity: Float = 981f) {
    val frames = ArrayList<FloatArray>()
    var contacts = 0
        private set
    private val width = SomaShirt.ACROSS
    private val ring = width-1
    private val top = SomaShirt.LOWER / 2
    private val dt = 1f/90f

    // Angular cross sections of the torso and base layer. Ignore arms in the torso collider.
    private class Envelope(body: FittedSoma, layers: List<SurfaceMesh>) {
        private val bins = 96
        private val rows = Array(220) { FloatArray(bins) }
        private fun angle(x: Float,z: Float) = (atan2(z,x)+PI.toFloat())*(bins/(2f*PI.toFloat()))
        init {
            val ux=FloatArray(bins){ cos(2f*PI.toFloat()*it/bins-PI.toFloat()) }
            val uz=FloatArray(bins){ sin(2f*PI.toFloat()*it/bins-PI.toFloat()) }
            for(mesh in layers+body.surface) {
                val p=mesh.points
                val faces=mesh.triangles
                for(t in faces.indices step 3) {
                    if(mesh===body.surface && (body.armInfluence[faces[t]]+body.armInfluence[faces[t+1]]+
                        body.armInfluence[faces[t+2]])>.95f) continue
                    val ya=p[faces[t]*3+1];val yb=p[faces[t+1]*3+1];val yc=p[faces[t+2]*3+1]
                    val low=max(0,ceil(minOf(ya,yb,yc)).toInt())
                    val high=min(219,floor(maxOf(ya,yb,yc)).toInt())
                    for (y in low..high) {
                        var ax=0f; var az=0f; var bx=0f; var bz=0f; var count=0
                        for (e in 0..2) {
                            val i=faces[t+e]*3; val j=faces[t+(e+1)%3]*3
                            if ((p[i+1]>y)==(p[j+1]>y)) continue
                            val f=(y-p[i+1])/(p[j+1]-p[i+1])
                            val x=p[i]+f*(p[j]-p[i]); val z=p[i+2]+f*(p[j+2]-p[i+2])
                            if(count++==0){ax=x;az=z}else{bx=x;bz=z}
                        }
                        if(count!=2) continue
                        // Intersect the horizontal triangle segment with each covered radial ray.
                        val start=angle(ax,az)
                        var end=angle(bx,bz)
                        if(end-start>bins/2) end-=bins
                        if(start-end>bins/2) end+=bins
                        val dx=bx-ax; val dz=bz-az
                        for (ray in ceil(min(start,end)).toInt()..floor(max(start,end)).toInt()) {
                            val j=(ray+bins)%bins
                            val det=ux[j]*dz-uz[j]*dx
                            if(abs(det)<1e-6f) continue
                            val distance=(ax*dz-az*dx)/det
                            if(distance>0f) rows[y][j]=max(rows[y][j],distance+.46f)
                        }
                    }
                }
            }
        }
        fun radius(x: Float,y: Float,z: Float): Float {
            val a = angle(x,z)
            val k = y.toInt().coerceIn(0,218)
            fun sample(i: Int): Float {
                val l=rows[i][a.toInt()%bins]
                return l+(rows[i][(a.toInt()+1)%bins]-l)*(a-a.toInt())
            }
            return sample(k)+(sample(k+1)-sample(k))*(y-k)
        }
    }

    fun simulate(parts: List<SurfaceMesh>, body: FittedSoma, layers: List<SurfaceMesh>, style: SomaStyle) {
        val collider=Envelope(body,layers)
        val count=ring*(top+1)
        val rest=FloatArray(count*3)
        val original=parts.map { it.points.copyOf() }
        for (i in 0 until count) {
            val col=i%ring
            val p=original[col/(ring/2)]
            val start=(i/ring*2*width+col*2%ring)*3
            p.copyInto(rest,3*i,start,start+3)
        }
        val x=rest.copyOf()
        val prev=x.copyOf()
        val density=(.006f+.020f*style.fabric.weight.toFloat())
        val inv=FloatArray(count)
        val a=IntArray(count*6)
        val b=IntArray(a.size)
        val length=FloatArray(a.size)
        val alpha=FloatArray(a.size)
        val lambda=FloatArray(a.size)
        var n=0
        fun distance(i: Int,j: Int): Float {
            val dx=rest[i]-rest[j]
            val dy=rest[i+1]-rest[j+1]
            val dz=rest[i+2]-rest[j+2]
            return sqrt(dx*dx+dy*dy+dz*dz)
        }
        val flex=style.fabric.drape.toFloat()
        for (i in 0 until top*ring) {
            fun link(offset: Int, up: Int, compliance: Float) {
                val j=(i/ring+up)*ring+(i%ring+offset+ring)%ring
                if (j>=count) return
                a[n]=3*i; b[n]=3*j
                length[n]=distance(3*i,3*j)
                alpha[n]=compliance/(dt*dt)
                n++
            }
            link(1,0,.00004f); link(0,1,.00002f)
            val area=length[n-1]*length[n-2]
            inv[i]=1f/(density*area.coerceIn(.45f,12f))
            link(1,1,.002f+flex*.009f); link(-1,1,.002f+flex*.009f)
            // Second-neighbour distance approximates resistance to bending.
            link(2,0,.012f+.16f*flex); link(0,2,.012f+.16f*flex)
        }
        // Long-range extension limits prevent numerical stretching down the warp.
        val limit=FloatArray(count)
        for (i in top*ring-1 downTo 0) {
            limit[i]=limit[i+ring]+distance(3*i,3*(i+ring))*1.002f
        }
        // A sewn hem tape limits total loop extension. Scale around the moving
        // centroid so a gust can still translate the bottom of the garment.
        val tape=FloatArray(4) { row ->
            var sum=0f
            for (c in 0 until ring) sum+=distance(3*(row*ring+c),3*(row*ring+(c+1)%ring))
            sum
        }
        fun constrainTape() {
            for (row in tape.indices) {
                var sx=0f; var sz=0f; var arc=0f
                val base=row*ring*3
                for(c in 0 until ring) {
                    val k=base+3*c; val l=base+3*((c+1)%ring)
                    sx+=x[k]; sz+=x[k+2]
                    val dx=x[k]-x[l]; val dy=x[k+1]-x[l+1]; val dz=x[k+2]-x[l+2]
                    arc+=sqrt(dx*dx+dy*dy+dz*dz)
                }
                if(arc<=tape[row]) continue
                val gain=(1f-tape[row]/arc)*(.94f-.28f*row)
                for(c in 0 until ring) {
                    val k=base+3*c
                    x[k]-=gain*(x[k]-sx/ring)
                    x[k+2]-=gain*(x[k+2]-sz/ring)
                }
            }
        }
        fun output() {
            val frame=if(record) FloatArray(width*(2*top+1)*6) else null
            for (side in 0..1) for (row in 0..2*top) for (col in 0 until width) {
                val pos=3*(row*width+col)
                val u=(side*ring/2+col/2)%ring
                val v=row/2
                val p=parts[side].points
                for (axis in 0..2) {
                    fun shift(r: Int,c: Int): Float {
                        val k=3*(r*ring+c%ring)+axis
                        return x[k]-rest[k]
                    }
                    fun along(r: Int)=if(col%2==0) shift(r,u) else .5f*(shift(r,u)+shift(r,u+1))
                    val delta=if(row%2==0) along(v) else .5f*(along(v)+along(v+1))
                    p[pos+axis]=original[side][pos+axis]+delta
                    if(frame!=null) frame[side*frame.size/2+pos+axis]=p[pos+axis]*.01f
                }
            }
            if(frame!=null) frames.add(frame)
        }
        if(record) output()
        for (step in 0 until 72) {
            val wind=if(step<32) gust*sin(PI.toFloat()*step/32f) else 0f
            for (i in 0 until top*ring) {
                val k=i*3
                val force=wind*(1f-i/ring/top.toFloat())*.013f/density
                for (axis in 0..2) {
                    val j=k+axis
                    val acc=when(axis){0->force;1->-gravity;else->0f}
                    val v=(x[j]-prev[j])*.936f
                    prev[j]=x[j]
                    x[j]+=v+acc*dt*dt
                }
            }
            lambda.fill(0f)
            repeat(7) { pass ->
                for (index in 0 until n) {
                    val m=if((pass+step)%2==0) index else n-1-index
                    val i=a[m]; val j=b[m]
                    val w=inv[i/3]; val q=inv[j/3]
                    val dx=x[i]-x[j]; val dy=x[i+1]-x[j+1]; val dz=x[i+2]-x[j+2]
                    val d=sqrt(dx*dx+dy*dy+dz*dz)
                    if(d<1e-6f) continue
                    val dl=(length[m]-d-alpha[m]*lambda[m])/(w+q+alpha[m])
                    lambda[m]+=dl
                    val f=w*dl/d; val g=q*dl/d
                    x[i]+=dx*f; x[i+1]+=dy*f; x[i+2]+=dz*f
                    x[j]-=dx*g; x[j+1]-=dy*g; x[j+2]-=dz*g
                }
                for(i in 0 until top*ring) {
                    val k=i*3
                    val anchor=(top*ring+i%ring)*3
                    val dx=x[k]-x[anchor]; val dy=x[k+1]-x[anchor+1]; val dz=x[k+2]-x[anchor+2]
                    val d=sqrt(dx*dx+dy*dy+dz*dz)
                    if(d>limit[i] && d>0f) {
                        val f=(d-limit[i])/d
                        x[k]-=f*dx; x[k+1]-=f*dy; x[k+2]-=f*dz
                    }
                }
                if(pass==3 || pass==6) repeat(if(pass==6) 4 else 1) { sweep ->
                    constrainTape()
                    val end=if (sweep==0) top*ring else tape.size*ring
                    for(i in 0 until end) {
                    val k=i*3
                    val r=hypot(x[k],x[k+2])
                    val surface=collider.radius(x[k],x[k+1],x[k+2])
                    if(r<surface && r>.01f) {
                        x[k]*=surface/r; x[k+2]*=surface/r
                        contacts++
                        if(pass==6 && sweep==0) for(axis in 0..2) prev[k+axis]+=.46f*(x[k+axis]-prev[k+axis])
                    }
                }
                }
            }
            if(record && step%3==2) output()
        }
        if(!record) output()
    }
}
