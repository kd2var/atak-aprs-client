package org.takx.aprs.plugin;

import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.takx.aprs.receive.PacketEvent;
import org.takx.aprs.core.AprsDecoder;

/** One counter per logical position, independent of the rolling display window. */
final class BeaconLog {
    record Row(Instant time,String call,String via,String reason,String packet){}
    private final Path file;
    private final ArrayDeque<Row> rows=new ArrayDeque<>();
    private long total, revision, saved;
    private int limit=200;
    private boolean writable=true;
    BeaconLog(Path file){this.file=file;}
    static boolean position(PacketEvent p){
        return p.error()==null && p.report()!=null && p.report().kind()==AprsDecoder.Kind.STATION
                && p.report().position()!=null;
    }
    synchronized void restore() throws IOException {
        if(!Files.exists(file))return;
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))){
            if(in.readInt()!=1)throw new IOException("Unknown beacon log");
            total=in.readLong();
            int count=in.readInt();
            if(count<0||count>2000)throw new IOException("Invalid beacon count");
            for(int i=0;i<count;i++)rows.add(new Row(Instant.ofEpochMilli(in.readLong()),
                    in.readUTF(),in.readUTF(),in.readUTF(),in.readUTF()));
        }catch(IOException failure){writable=false;throw failure;}
    }
    synchronized long count(){return total;}
    synchronized List<Row> snapshot(){return List.copyOf(rows);}
    synchronized Row latest(){return rows.peekFirst();}
    synchronized void add(PacketEvent packet,String via,String reason){
        rows.addFirst(new Row(packet.receivedAt(),packet.source().toString(),via,reason,PacketMonitor.raw(packet)));
        total++;revision++;limit(limit);
    }
    synchronized void limit(int size){
        if(size<1||size>2000)throw new IllegalArgumentException("Keep 1–2000 beacons per direction");
        limit=size;
        while(rows.size()>limit){rows.removeLast();revision++;}
    }
    synchronized void delete(Row row){
        if(row==null)rows.clear();else rows.remove(row);
        revision++;
    }
    void save() throws IOException {
        long version,counter;
        List<Row> entries;
        synchronized(this){
            if(saved==revision||!writable)return;
            version=revision;counter=total;entries=snapshot();
        }
        AtomicFile.write(file,stream->{
            var out=new DataOutputStream(new BufferedOutputStream(stream));
            out.writeInt(1);out.writeLong(counter);out.writeInt(entries.size());
            for(var r:entries){
                out.writeLong(r.time.toEpochMilli());out.writeUTF(r.call);out.writeUTF(r.via);
                out.writeUTF(r.reason);out.writeUTF(r.packet);
            }
            out.flush();
        });
        synchronized(this){saved=version;}
    }
}
