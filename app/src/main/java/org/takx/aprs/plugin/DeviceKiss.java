package org.takx.aprs.plugin;

import android.bluetooth.*;
import android.content.Context;
import android.hardware.usb.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.Duration;
import java.util.function.Consumer;
import org.takx.aprs.kiss.KissStreamClient;
import org.takx.aprs.transport.RfFrame;

/** Only byte streams and connection lifetime live here. KISS parsing stays in the Java engine. */
final class DeviceKiss extends KissStreamClient {
    DeviceKiss(Context context,RfSettings profile,String address,int baud,Consumer<RfFrame> sink){
        super(profile.mode().toString(),profile.radioPort(),Duration.ofSeconds(1),false,sink,
            () -> switch(profile.mode()){
                case USB -> new Serial(context,address,baud);
                case BLE -> new Ble(context,address);
                case BLUETOOTH_KISS -> new Classic(context,address);
                default -> throw new IOException("Unknown device type");
            });
    }

    static BluetoothDevice paired(Context context,String address) throws IOException {
        var adapter=context.getSystemService(BluetoothManager.class).getAdapter();
        if(adapter==null || !adapter.isEnabled()) throw new IOException("Bluetooth disabled");
        if(!BluetoothAdapter.checkBluetoothAddress(address)) throw new IOException("Select a device");
        return adapter.getRemoteDevice(address);
    }

    private static final class Classic implements Channel {
        final BluetoothSocket socket;
        Classic(Context ctx,String address) throws IOException {
            socket=paired(ctx,address).createRfcommSocketToServiceRecord(
                    UUID.fromString("00001101-0000-1000-8000-00805f9b34fb"));
        }
        public void connect() throws IOException {
            var timer=Executors.newSingleThreadScheduledExecutor();
            var timeout=timer.schedule(()->{try{socket.close();}catch(IOException ignored){}},15,TimeUnit.SECONDS);
            try {socket.connect();} finally {timeout.cancel(false);timer.shutdownNow();}
        }
        public InputStream input() throws IOException{return socket.getInputStream();}
        public OutputStream output() throws IOException{return socket.getOutputStream();}
        public void close() throws IOException{socket.close();}
    }

    /** APRS.fi KISS service. Each operation waits for the preceding callback. */
    private static final class Ble extends BluetoothGattCallback implements Channel {
        static final UUID SERVICE=UUID.fromString("00000001-ba2a-46c9-ae49-01b0961f68bb");
        static final UUID TX=UUID.fromString("00000002-ba2a-46c9-ae49-01b0961f68bb");
        static final UUID RX=UUID.fromString("00000003-ba2a-46c9-ae49-01b0961f68bb");
        static final UUID CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
        final Context context;
        final BluetoothDevice device;
        final CountDownLatch ready=new CountDownLatch(1);
        final BlockingQueue<byte[]> inbox=new ArrayBlockingQueue<>(256);
        final BlockingQueue<Integer> writes=new ArrayBlockingQueue<>(1);
        volatile BluetoothGatt gatt;
        volatile boolean closed;
        volatile int payload=20;
        volatile String reason="BLE connection lost";
        BluetoothGattCharacteristic tx;
        Ble(Context ctx,String address)throws IOException {context=ctx;device=paired(ctx,address);}
        public void connect() throws IOException {
            synchronized(this){
                if(closed) throw new IOException(reason);
                gatt=device.connectGatt(context,false,this,BluetoothDevice.TRANSPORT_LE);
                if(gatt==null) throw new IOException("BLE unavailable");
            }
            try {
                if(!ready.await(20,TimeUnit.SECONDS)) throw new IOException("BLE setup timed out");
                if(closed) throw new IOException(reason);
            }catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
        }
        void fail(String message){reason=message;close();}
        @Override public void onConnectionStateChange(BluetoothGatt g,int code,int state){
            if(closed)return;
            if(code!=0||state==BluetoothProfile.STATE_DISCONNECTED){fail("BLE disconnected");return;}
            try {
                if(state==BluetoothProfile.STATE_CONNECTED && !g.discoverServices())fail("BLE discovery failed");
            } catch(SecurityException denied){fail("Bluetooth permission denied");}
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int code){
            if(closed)return;
            try { subscribe(g,code); }
            catch(SecurityException denied){fail("Bluetooth permission denied");}
        }
        private void subscribe(BluetoothGatt g,int code){
            var s=g.getService(SERVICE);
            if(code!=0||s==null){fail("No APRS.fi KISS service");return;}
            var rx=s.getCharacteristic(RX);
            tx=s.getCharacteristic(TX);
            if(tx==null||rx==null||rx.getDescriptor(CCCD)==null||!g.setCharacteristicNotification(rx,true)){
                fail("KISS notifications unavailable");return;
            }
            int props=tx.getProperties();
            if((props&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0)tx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            else if((props&BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)!=0)tx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
            else {fail("KISS characteristic is read only");return;}
            var d=rx.getDescriptor(CCCD);
            d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            if(!g.writeDescriptor(d))fail("BLE subscription failed");
        }
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int code){
            if(closed||!CCCD.equals(d.getUuid()))return;
            if(code!=0)fail("BLE subscription rejected");
            else try { if(!g.requestMtu(185))ready.countDown(); }
            catch(SecurityException denied){fail("Bluetooth permission denied");}
        }
        @Override public void onMtuChanged(BluetoothGatt g,int mtu,int code){
            if(code==0)payload=Math.max(20,Math.min(512,mtu-3));
            ready.countDown();
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){
            incoming(c,c.getValue());
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] data){
            incoming(c,data);
        }
        void incoming(BluetoothGattCharacteristic c,byte[] bytes){
            if(!closed&&RX.equals(c.getUuid())&&bytes!=null&&bytes.length>0&&!inbox.offer(bytes.clone()))
                fail("BLE input overflow");
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int status){
            if(!closed&&TX.equals(c.getUuid()))writes.offer(status);
        }
        final InputStream in=new InputStream(){
            byte[] data=new byte[0];int off;
            public int read()throws IOException{
                if(off==data.length){
                    if(closed)throw new IOException(reason);
                    try{data=inbox.take();off=0;}catch(InterruptedException e){throw new InterruptedIOException();}
                    if(data.length==0)throw new IOException(reason);
                }
                return data[off++]&255;
            }
            public int read(byte[] b,int start,int len)throws IOException{
                if(len==0)return 0;
                b[start]=(byte)read();
                int n=Math.min(len-1,data.length-off);
                System.arraycopy(data,off,b,start+1,n);off+=n;return n+1;
            }
        };
        public InputStream input(){return in;}
        public OutputStream output(){return new OutputStream(){
            public void write(int b)throws IOException{write(new byte[]{(byte)b});}
            public void write(byte[] bytes,int off,int len)throws IOException{
                while(len>0){
                    int n=Math.min(payload,len);
                    synchronized(Ble.this){
                        if(closed)throw new IOException(reason);
                        tx.setValue(Arrays.copyOfRange(bytes,off,off+n));
                        if(!gatt.writeCharacteristic(tx))throw new IOException("BLE write refused");
                    }
                    try{
                        Integer code=writes.poll(5,TimeUnit.SECONDS);
                        if(code==null||code!=0)throw new IOException("BLE write failed");
                    }catch(InterruptedException e){throw new InterruptedIOException();}
                    off+=n;len-=n;
                }
            }
        };}
        public synchronized void close(){
            if(closed)return;
            closed=true;ready.countDown();writes.offer(-1);inbox.clear();inbox.offer(new byte[0]);
            if(gatt!=null){
                try{gatt.disconnect();}catch(SecurityException denied){reason="Bluetooth permission denied";}
                try{gatt.close();}catch(SecurityException denied){reason="Bluetooth permission denied";}
            }
        }
    }

    /** Single CDC ACM serial function, 8N1. No vendor-specific configuration. */
    static final class Serial implements Channel {
        final UsbManager manager;final String address;final int baud;
        volatile UsbDeviceConnection connection;
        volatile boolean closed;
        UsbEndpoint rx,tx;
        Serial(Context ctx,String address,int baud){
            manager=ctx.getSystemService(UsbManager.class);this.address=address;this.baud=baud;
        }
        public synchronized void connect() throws IOException {
            UsbDevice device=manager.getDeviceList().get(address);
            if(closed||device==null||!manager.hasPermission(device))throw new IOException("Select and authorize the USB TNC");
            UsbInterface control=null,data=null;
            for(int i=0;i<device.getInterfaceCount();i++){
                var f=device.getInterface(i);
                if(f.getInterfaceClass()==UsbConstants.USB_CLASS_COMM&&f.getInterfaceSubclass()==2)control=f;
                if(f.getInterfaceClass()==UsbConstants.USB_CLASS_CDC_DATA){
                    if(data!=null)throw new IOException("Multiple USB serial ports unsupported");
                    data=f;
                }
            }
            if(control==null||data==null)throw new IOException("Requires a USB CDC ACM serial TNC");
            for(int i=0;i<data.getEndpointCount();i++){
                var ep=data.getEndpoint(i);
                if(ep.getType()==UsbConstants.USB_ENDPOINT_XFER_BULK){
                    if(ep.getDirection()==UsbConstants.USB_DIR_IN)rx=ep;else tx=ep;
                }
            }
            if(rx==null||tx==null||baud<300||baud>3000000)throw new IOException("Check USB serial settings");
            connection=manager.openDevice(device);
            if(connection==null||!connection.claimInterface(control,false)||!connection.claimInterface(data,false))
                throw new IOException("USB serial port busy");
            byte[] coding=java.nio.ByteBuffer.allocate(7).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    .putInt(baud).put((byte)0).put((byte)0).put((byte)8).array();
            if(connection.controlTransfer(0x21,0x20,0,control.getId(),coding,7,1500)!=7)
                throw new IOException("USB line coding rejected");
        }
        public InputStream input(){return new InputStream(){
            public int read()throws IOException{byte[] one=new byte[1];read(one);return one[0]&255;}
            public int read(byte[] data,int off,int len)throws IOException{
                if(len==0)return 0;
                while(!closed){
                    long before=android.os.SystemClock.elapsedRealtime();
                    int n=connection.bulkTransfer(rx,data,off,len,500);
                    if(n>0)return n;
                    if(!manager.getDeviceList().containsKey(address)||n<0&&android.os.SystemClock.elapsedRealtime()-before<100)
                        throw new IOException("USB TNC disconnected");
                }
                throw new EOFException();
            }
        };}
        public OutputStream output(){return new OutputStream(){
            public void write(int b)throws IOException{write(new byte[]{(byte)b});}
            public void write(byte[] data,int off,int len)throws IOException{
                while(len>0){
                    if(closed)throw new EOFException();
                    int n=connection.bulkTransfer(tx,data,off,len,2000);
                    if(n<=0)throw new IOException("USB write failed");
                    off+=n;len-=n;
                }
            }
        };}
        public synchronized void close(){closed=true;if(connection!=null)connection.close();}
    }
}
