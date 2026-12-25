package org.takx.aprs.plugin;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.takx.aprs.agwpe.AgwpeTransport;
import org.takx.aprs.kiss.KissTcpClient;
import org.takx.aprs.transport.RfFrame;
import org.takx.aprs.transport.RfTransport;
import org.takx.aprs.agwpe.AgwpeFrame;
import org.takx.aprs.receive.AprsReceiver;
import org.takx.aprs.receive.PacketEvent;
import org.takx.aprs.core.AprsBroadcast;
import org.takx.aprs.core.AprsBroadcast.Bulletin;
import org.takx.aprs.core.Ax25Decoder.Address;
import org.takx.aprs.core.PositionBeacon;
import org.takx.aprs.is.AprsIsClient;
import org.takx.aprs.is.RangeFilter;
import org.takx.aprs.core.ObjectPacket;
import org.takx.aprs.core.AprsDecoder.Symbol;
import java.util.concurrent.CompletableFuture;
import org.takx.aprs.core.PositionBeacon.Coordinates;
import org.takx.aprs.station.StationRepository;
import org.takx.aprs.station.StationRepository.Station;

final class PluginSession implements AutoCloseable {
    private static final org.takx.aprs.Log LOG = new org.takx.aprs.Log(PluginSession.class.getName());
    private final Clock clock;
    private final Path internetFile;
    private final Path directory;
    final AprsNotifications notifications;
    private AprsIsSettings internetSettings = AprsIsSettings.defaults();
    private volatile AprsIsClient internet;
    private boolean internetRequested;
    private boolean manualRf;
    private long nextFilterCheck;
    private Coordinates ownPosition;
    private final java.util.concurrent.ExecutorService internetWriter = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "aprs-is-writer");
        thread.setDaemon(true);
        return thread;
    });
    private final Path settingsFile;
    private final Path rfSettingsFile;
    private final Path stationSettingsFile;
    private final Path beaconSettingsFile;
    private final StationStore store;
    private final EntityStore entities;
    private final PublishedObjects publishedObjects;
    private final MessageService messages;
    private final BroadcastStore broadcasts;
    private final java.util.concurrent.atomic.AtomicBoolean resetBulletins = new java.util.concurrent.atomic.AtomicBoolean();
    private final BulletinSchedule bulletinSchedule = new BulletinSchedule();
    static final int MANAGEMENT_LIMIT = 64;
    private final java.util.concurrent.Semaphore management = new java.util.concurrent.Semaphore(MANAGEMENT_LIMIT);
    private final java.util.concurrent.Semaphore broadcastReceives = new java.util.concurrent.Semaphore(256);
    private final ScheduledExecutorService broadcastWorker = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "aprs-broadcasts");
        thread.setDaemon(true);
        return thread;
    });
    private volatile String broadcastWarning = "";
    private volatile boolean broadcastRestored;
    private final Path objectSettingsFile;
    private ObjectSettings objectSettings = ObjectSettings.defaults();
    private final ObjectSchedule objectSchedule = new ObjectSchedule();
    private boolean objectPending;
    private boolean automaticPending;
    private boolean receiveDiagnostics;
    private volatile String objectStatus = " ";
    private final Path stationFile;
    private final StationRepository stations;
    final BeaconLog tx,rx;
    volatile String beaconDiagnostic="";
    volatile Runnable markerChanged=()->{};
    private final PacketMonitor monitor = new PacketMonitor(1000);
    private ConnectionSettings settings;
    private RfSettings rfSettings = RfSettings.defaults();
    private StationSettings stationSettings = StationSettings.defaults();
    private volatile BeaconSettings beaconSettings = BeaconSettings.defaults();
    private final BeaconScheduler beacons;
    private final java.util.concurrent.ExecutorService beaconWorker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "aprs-beacon");
        thread.setDaemon(true);
        return thread;
    });
    interface DeviceFactory {
        RfTransport open(RfSettings profile, java.util.function.Consumer<RfFrame> receiver);
    }
    DeviceFactory devices;
    private volatile RfTransport client;
    private volatile long connectionGeneration;
    private boolean running;
    private boolean deferredRf;
    private static final String WAITING_READERS = "Waiting for previous APRS readers to stop";

    private long savedRevision;
    private final Object saveLock = new Object();
    private volatile String warning = "";

    private final ScheduledExecutorService persistence = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "aprs-snapshot");
        thread.setDaemon(true);
        return thread;
    });

    private final ScheduledExecutorService messageWorker = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "aprs-messages");
        thread.setDaemon(true);
        return thread;
    });

    PluginSession(Path directory, Clock clock) {
        this(directory, clock, new AprsNotifications(directory.resolve("notifications.properties")));
    }

    PluginSession(Path directory, Clock clock, AprsNotifications notifications) {
        this.clock = clock;
        this.directory = directory;
        this.notifications = notifications;
        internetFile = directory.resolve("aprs-is.properties");
        settingsFile = directory.resolve("connection.properties");
        rfSettingsFile = directory.resolve("rf-transport.properties");
        stationSettingsFile = directory.resolve("station-display.properties");
        objectSettingsFile = directory.resolve("objects.properties");
        tx=new BeaconLog(directory.resolve("positions-tx.bin"));
        rx=new BeaconLog(directory.resolve("positions-rx.bin"));
        beaconSettingsFile = directory.resolve("beacon.properties");
        beacons = new BeaconScheduler(clock, beaconWorker);
        stationFile = directory.resolve("stations.bin");
        store = new StationStore(stationFile);
        publishedObjects = new PublishedObjects(directory.resolve("published-objects.properties"));
        entities = new EntityStore(directory.resolve("entities.bin"), clock, this::localObject);
        broadcasts = new BroadcastStore(directory.resolve("broadcasts.properties"), clock, notifications::accepted);
        messages = new MessageService(directory.resolve("messages.bin"), clock, entry -> notifications.accepted(
                new AprsNotifications.Alert(AprsNotifications.Category.PERSONAL,
                        entry.sender().toString(), entry.recipient().toString(), entry.text(), entry.time(), entry.number())));
        stations = new StationRepository(clock, StationRepository.Config.defaults());
        settings = ConnectionSettings.defaults();
    }

    synchronized void start() {
        if (!active()) {
            throw new IllegalStateException("Create a new APRS session after stopping");
        }
        if (running) {
            return;
        }
        try {
            tx.restore();rx.restore();
        } catch(IOException e){warn("Beacon history unavailable",e);}
        try {
            stationSettings = StationSettings.load(stationSettingsFile);
        } catch (IOException failure) {
            warn("Station settings could not be restored", failure);
        }
        stations.setRetention(stationSettings.staleAfter(), stationSettings.expireAfter());
        entities.setRetention(stationSettings.expireAfter());
        try {
            beaconSettings = BeaconSettings.load(beaconSettingsFile);
            beacons.configure(beaconSettings);
        } catch (IOException failure) {
            warn("Beacon settings could not be restored", failure);
        }
        try {
            store.restore(stations,reception);
            if (java.nio.file.Files.exists(stationFile)) savedRevision = -1;
        } catch (IOException failure) {
            warn("Station cache could not be restored", failure);
        }
        try {
            publishedObjects.restore();
        } catch (IOException failure) {
            warn("Published APRS objects could not be restored", failure);
        }
        try {
            entities.restore();
        } catch (IOException failure) {
            warn("APRS objects and items could not be restored", failure);
        }
        try {
            messages.restore();
            messages.cancelSession();
        } catch (IOException failure) {
            warn("APRS messages could not be restored", failure);
        }
        try {
            settings = ConnectionSettings.load(settingsFile);
        } catch (IOException failure) {
            warn("Connection settings could not be restored", failure);
        }
        try {
            objectSettings = ObjectSettings.load(objectSettingsFile);
            receiveDiagnostics = ConnectionSettings.loadDiagnostics(settingsFile);
        } catch (IOException failure) {
            warn("APRS object or diagnostic settings could not be restored", failure);
        }
        try {
            rfSettings = RfSettings.load(rfSettingsFile);
        } catch (IOException failure) {
            warn("RF transport settings could not be restored", failure);
        }
        try {
            internetSettings = AprsIsSettings.load(internetFile);
        } catch (IOException failure) {
            warn("APRS-IS settings could not be restored", failure);
        }
        broadcastWorker.execute(() -> {
            try {
                broadcasts.restore();
            } catch (IOException failure) {
                broadcastFailure(failure);
            } finally {
                broadcastRestored = true;
            }
        });
        internetRequested = false;
        running = true;
        restartConnection();
        persistence.scheduleWithFixedDelay(this::persist, 10, 10, TimeUnit.SECONDS);
        broadcastWorker.scheduleWithFixedDelay(this::bulletinTick, 0, 1, TimeUnit.SECONDS);
        broadcastWorker.scheduleWithFixedDelay(() -> {
            try {
                broadcasts.expire();
            } catch (IOException failure) {
                broadcastFailure(failure);
            }
        }, 1, 1, TimeUnit.MINUTES);
        messageWorker.scheduleWithFixedDelay(this::messageTick, 0, 1, TimeUnit.SECONDS);
        persistence.scheduleWithFixedDelay(this::objectTick, 0, 1, TimeUnit.SECONDS);
    }

    synchronized void configure(ConnectionSettings next) throws IOException {
        configure(next, receiveDiagnostics);
    }

    synchronized boolean receiveDiagnostics() { return receiveDiagnostics; }

    synchronized void configure(ConnectionSettings next, boolean diagnostics) throws IOException {
        configureRf(rfSettings, next, diagnostics);
    }

    synchronized RfSettings rfSettings() { return rfSettings; }

    synchronized String transportName() { return rfSettings.mode().toString(); }

    synchronized void configureRf(RfSettings nextRf, ConnectionSettings nextAgwpe, boolean diagnostics)
            throws IOException {
        if (client!=null) disconnectRf();
        nextAgwpe.save(settingsFile, diagnostics);
        nextRf.save(rfSettingsFile);
        rfSettings=nextRf;
        settings=nextAgwpe;
        receiveDiagnostics=diagnostics;
        warning="";
    }

    private void cancelRadioWork() {
        try { messages.cancelSession(); } catch(IOException e){warn("Could not persist canceled messages",e);}
        broadcastWorker.execute(bulletinSchedule::stopAll);
    }
    boolean radioReady(){var radio=client; return radio!=null && radio.status()==RfTransport.Status.CONNECTED;}
    synchronized void connectRf() {
        if (client!=null && client.status()!=RfTransport.Status.DISCONNECTED) return;
        cancelRadioWork();
        if(!internetRequested || !internetSettings.transmit())endTracking();
        manualRf = true;
        if (active() && running && (client == null || client.status() == RfTransport.Status.DISCONNECTED)) {
            restartConnection();
        }
    }

    synchronized void disconnectRf() throws IOException {
        manualRf = false;
        if(!internetRequested || !internetSettings.transmit())endTracking();
        restartConnection();
        cancelRadioWork();
    }

    synchronized AprsIsSettings internetSettings() { return internetSettings; }

    synchronized void configureInternet(AprsIsSettings next) throws IOException {
        boolean restart = internetSettings.enabled() != next.enabled()
                || !internetSettings.transmit() && next.transmit()
                || !internetSettings.host().equals(next.host()) || internetSettings.port() != next.port()
                || next.transmit() && !internetSettings.passcode().equals(next.passcode());
        if (restart) {
            internetRequested=false;
            closeInternet();
        }
        if (!next.enabled()) {
            internetRequested = false;
        }
        if (!next.transmit() && internet != null) {
            internet.suppressTransmission();
        }
        internetSettings = next;
        next.save(internetFile);
        internetTick(ownPosition);
    }

    synchronized void connectInternet() {
        if (!internetSettings.enabled()) {
            throw new IllegalStateException("Enable APRS-IS first");
        }
        if(internet!=null && internet.state().status().startsWith("Disconnected")) closeInternet();
        if(!internetRequested && !manualRf && !radioReady())endTracking();
        internetRequested = true;
        internetTick(ownPosition);
    }

    synchronized void disconnectInternet() {
        if(!manualRf && !radioReady())endTracking();
        internetRequested = false;
        closeInternet();
    }

    private final FilterUpdates filters = new FilterUpdates(internetWriter);

    private void closeInternet() {
        filters.clear();
        var previous = internet;
        internet = null;
        if (previous != null) {
            retire(previous.readerThread());
            previous.close();
        }
    }

    synchronized String internetStatus() {
        if (!internetRequested) return "Stopped";
        if (internet != null) return internet.state().status();
        if (messageRoute() == null) return "Configure the beacon callsign and SSID";
        return "A valid ATAK GPS position or manual center is required";
    }

    synchronized AprsIsClient.State internetState() {
        return internet == null ? new AprsIsClient.State(internetStatus(), false, 0, 0, null) : internet.state();
    }

    synchronized RangeFilter internetFilter() {
        Coordinates center = ownPosition == null ? internetSettings.fallback() : ownPosition;
        return center == null ? null : new RangeFilter(center, internetSettings.radiusKm());
    }

    synchronized void internetTick(Coordinates position) {
        ownPosition = position;
        if (active() && running && deferredRf && readerAvailable()) restartConnection();
        if (!active() || !running || !internetSettings.enabled() || !internetRequested) return;
        var filter = internetFilter();
        var route = messageRoute();
        if (filter == null || route == null) return;
        if (internet == null) {
            if (!readerAvailable()) return;
            var config = internetSettings.config(route.source());
            var clientRef = new java.util.concurrent.atomic.AtomicReference<AprsIsClient>();
            var next = new AprsIsClient(config, filter, line -> packetCallback("APRS-IS receive", () -> receiveInternet(clientRef.get(), line)));
            clientRef.set(next);
            internet = next;
            nextFilterCheck = 0;
            next.connect();
        } else if (System.currentTimeMillis() >= nextFilterCheck) {
            nextFilterCheck = System.currentTimeMillis() + 30000;
            var active = internet;
            filters.offer(() -> {
                if (!active() || internet != active) return;
                try {
                    active.updateFilter(filter);
                } catch (IOException ignored) {
                    // The client closes the broken connection and reconnects with the latest filter.
                }
            });
        }
    }

    private synchronized void receiveInternet(AprsIsClient source, String line) {
        if (active() && running && internetSettings.enabled() && internet == source) {
            var packet = AprsReceiver.decodeTnc2(clock.instant(), line);
            var envelope = new RfFrame(AprsIsClient.PROTOCOL, -1, new byte[0], packet.rawAx25());
            acceptPacket(packet, envelope, true);
        }
    }

    synchronized StationSettings stationSettings() { return stationSettings; }
    synchronized BeaconSettings beaconSettings() { return beaconSettings; }
    BeaconScheduler.State beaconState() { return beacons.state(); }

    synchronized void configureStations(StationSettings next) throws IOException {
        next.save(stationSettingsFile);
        stationSettings = next;
        stations.setRetention(next.staleAfter(), next.expireAfter());
        entities.setRetention(next.expireAfter());
        stations.expire();
    }

    synchronized void configureBeacon(BeaconSettings next) throws IOException {
        next.save(beaconSettingsFile);
        if(!next.automatic())endTracking();
        else sourceGeneration++;
        if (!beaconSettings.callsign().equals(next.callsign()) || beaconSettings.ssid() != next.ssid()) {
            objectSchedule.reset();
            if (active() && running && resetBulletins.compareAndSet(false, true)) {
                broadcastWorker.execute(() -> {
                    resetBulletins.set(false);
                    bulletinSchedule.stopAll();
                });
            }
            closeInternet();
        }
        beaconSettings = next;
        beacons.configure(next);
        internetTick(ownPosition);
    }

    MessageService messages() { return messages; }

    Path uiFile(String name) { return directory.resolve(name + ".properties"); }

    private List<MessageService.Entry> countedMessages;
    private BroadcastStore.Snapshot countedBroadcasts;
    private int personalUnread;
    private int groupsUnread;
    private int bulletinsUnread;

    // EDT only. Each store replaces its immutable history on a successful change.
    int unreadPersonal() {
        var current = messages.history();
        if (current != countedMessages) {
            personalUnread = (int) current.stream().filter(MessageService.Entry::unread).count();
            countedMessages = current;
        }
        return personalUnread;
    }

    int unreadGroups() {
        var current = broadcasts();
        if (current != countedBroadcasts) {
            groupsUnread = (int) current.history().stream().filter(BroadcastStore.GroupMessage::unread).count();
            bulletinsUnread = (int) current.received().stream().filter(BroadcastStore.Received::unread).count();
            countedBroadcasts = current;
        }
        return groupsUnread;
    }

    int unreadMessages() { return unreadPersonal() + unreadGroups(); }

    int unreadBulletins() {
        unreadGroups();
        return bulletinsUnread;
    }

    void readPersonal(java.util.List<MessageService.Entry> viewed) {
        markRead(messageWorker, () -> messages.markRead(viewed), !viewed.isEmpty());
    }

    void readGroups(java.util.List<BroadcastStore.GroupMessage> viewed) {
        markRead(broadcastWorker, () -> broadcasts.markGroupsRead(viewed), !viewed.isEmpty());
    }

    void readBulletins(java.util.List<BroadcastStore.Received> viewed) {
        markRead(broadcastWorker, () -> broadcasts.markBulletinsRead(viewed), !viewed.isEmpty());
    }

    private interface ReadAction { void run() throws IOException; }

    private void markRead(ScheduledExecutorService worker,
                          ReadAction action, boolean hasUnread) {
        if (!active() || !hasUnread) return;
        try {
            worker.execute(() -> {
                try {
                    action.run();
                } catch (IOException failure) {
                    warn("Could not save APRS unread state", failure);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException stopped) {
            // Session closed.
        }
    }

    synchronized MessageService.Entry queueMessage(Address recipient, String body) throws IOException {
        if (!active() || !running) {
            throw new IOException("APRS Client is stopped");
        }
        if(!radioReady()) throw new IOException("Start RF first");
        return messages.queue(beaconSettings.content(), recipient, body);
    }

    synchronized void retryMessage(MessageService.Entry entry) throws IOException {
        if (!active() || !running) {
            throw new IOException("APRS Client is stopped");
        }
        if(!radioReady()) throw new IOException("Start RF first");
        messages.retry(beaconSettings.content(), entry);
    }

    private BeaconSettings routeSettings;
    private PositionBeacon.Content cachedRoute;

    private synchronized PositionBeacon.Content messageRoute() {
        if (routeSettings != beaconSettings) {
            cachedRoute = beaconSettings.callsign().isEmpty() ? null : beaconSettings.content();
            routeSettings = beaconSettings;
        }
        return cachedRoute;
    }

    private void messageTick() {
        PositionBeacon.Content route;
        RfTransport connection;
        synchronized (this) {
            if (!active() || !running) {
                return;
            }
            if(manualRf && client!=null && client.status()==RfTransport.Status.DISCONNECTED){
                manualRf=false;
                cancelRadioWork();
            }
            route = messageRoute();
            connection = client;
        }
        try {
            messages.tick(route, new MessageService.Link() {
                @Override public boolean ready() {
                    return connection != null && connection.status() == RfTransport.Status.CONNECTED;
                }

                @Override public boolean submit(byte[] frame, java.util.function.BooleanSupplier maySubmit) throws IOException {
                    boolean sent=connection.sendRawFrame(frame, () -> active() && client==connection && maySubmit.getAsBoolean());
                    if(sent)packetCallback("TX monitor", () -> monitor.submittedBroadcast(AprsReceiver.decode(clock.instant(),connection.transmitPort(),frame),
                            connection.protocol(),"Personal message or ACK"));
                    return sent;
                }
            });
        } catch (IOException failure) {
            synchronized (this) {
                if (active() && running) {
                    warn("APRS message operation failed", failure);
                }
            }
        }
    }

    BroadcastStore.Snapshot broadcasts() { return broadcasts.snapshot(); }
    java.util.Set<String> activeBulletins() { return bulletinSchedule.active(); }
    String broadcastWarning() { return broadcastWarning; }
    boolean broadcastRestored() { return broadcastRestored; }

    @FunctionalInterface
    interface BroadcastAction { String run() throws IOException; }

    private static CompletableFuture<String> failed(IOException e) {
        CompletableFuture<String> f=new CompletableFuture<>();
        f.completeExceptionally(e);
        return f;
    }
    synchronized CompletableFuture<String> broadcastAction(BroadcastAction action) {
        if (!active() || !running) return failed(new IOException("APRS Client is stopped"));
        if (!management.tryAcquire()) return failed(
                new IOException("APRS management queue full. Try again shortly."));
        // Preserve FIFO boundaries across identity changes. A canceled future
        // must still release its permit when its queued task leaves the worker.
        resetBulletins.set(false);
        long expectedRadio=connectionGeneration;
        var result = new CompletableFuture<String>();
        broadcastWorker.execute(() -> {
            try {
                if (result.isCancelled()) return;
                if(expectedRadio!=connectionGeneration) throw new IOException("RF session changed");
                if (!active()) throw new IOException("APRS Client is stopped");
                result.complete(action.run());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            } finally {
                management.release();
            }
        });
        return result;
    }

    CompletableFuture<String> bulletinSettings(int days, String names) {
        return broadcastAction(() -> {
            broadcasts.configureBulletins(days, names);
            return "Bulletin settings saved";
        });
    }

    CompletableFuture<String> deleteBulletins(java.util.Set<BroadcastStore.Key> keys) {
        return broadcastAction(() -> {
            broadcasts.delete(keys);
            return "Received bulletins deleted";
        });
    }

    CompletableFuture<String> groupSettings(String previous, String name, boolean enabled) {
        return broadcastAction(() -> {
            broadcasts.configureGroup(previous, name, enabled);
            return "Group settings saved";
        });
    }

    CompletableFuture<String> sendGroup(String group, String body) {
        return broadcastAction(() -> {
            if (!broadcasts().groups().containsKey(group)) throw new IllegalArgumentException("Select a configured group");
            var rf = broadcastRf();
            if (rf == null) throw new IOException("Connect the selected RF transport and configure an APRS identity");
            if (rf.route().source().toString().equalsIgnoreCase(group)) {
                throw new IllegalArgumentException("The group address matches the local APRS identity");
            }
            submitBroadcast(rf, AprsBroadcast.encodeGroup(rf.route(), group, body), "Group message");
            broadcasts.groupMessage(new BroadcastStore.GroupMessage(group, rf.route().source().toString(),
                    body, "", clock.instant(), true));
            return "Submitted over RF · delivery unconfirmed";
        });
    }

    CompletableFuture<String> saveBulletin(String key, Bulletin bulletin, int minutes, boolean send) {
        return broadcastAction(() -> {
            String id = key == null ? java.util.UUID.randomUUID().toString() : key;
            var previous = broadcasts().outgoing().get(id);
            var next = new BroadcastStore.Outgoing(bulletin, minutes, previous == null ? null : previous.last(), "Saved");
            broadcasts.outgoing(id, next);
            if (activeBulletins().contains(id)) bulletinSchedule.start(id, minutes, clock.instant());
            return send ? transmitBulletin(id, next, broadcastRf()) : "Outgoing bulletin saved";
        });
    }

    enum BulletinAction { SEND, START, STOP, REMOVE }

    CompletableFuture<String> manageBulletin(String key, BulletinAction action) {
        return broadcastAction(() -> {
            var entry = broadcasts().outgoing().get(key);
            if (entry == null) throw new IllegalArgumentException("Select an outgoing bulletin");
            return switch (action) {
                case SEND -> transmitBulletin(key, entry, broadcastRf());
                case START -> {
                    var rf = broadcastRf();
                    if(rf==null) throw new IOException("Connect RF and configure an APRS callsign first");
                    var now = clock.instant();
                    bulletinSchedule.connection(rf == null ? null : rf.connection(),
                            rf == null ? 0 : rf.generation(), broadcasts().outgoing(), now);
                    bulletinSchedule.start(key, entry.minutes(), now);
                    yield "Periodic RF transmission enabled for this session";
                }
                case STOP -> {
                    bulletinSchedule.stop(key);
                    yield "Periodic transmission stopped";
                }
                case REMOVE -> {
                    bulletinSchedule.stop(key);
                    broadcasts.outgoing(key, null);
                    yield "Outgoing bulletin removed";
                }
            };
        });
    }

    private record BroadcastRf(RfTransport connection, long generation, PositionBeacon.Content route) {}

    private synchronized BroadcastRf broadcastRf() {
        var route = messageRoute();
        long generation = client == null ? 0 : client.connectedSession();
        return active() && running && route != null && generation != 0 ? new BroadcastRf(client, generation, route) : null;
    }

    private synchronized boolean currentBroadcastRf(BroadcastRf rf) {
        return active() && running && client == rf.connection() && client.connectedSession() == rf.generation()
                && rf.route().equals(messageRoute());
    }

    private void submitBroadcast(BroadcastRf rf, byte[] frame, String type) throws IOException {
        if (!rf.connection().sendRawFrame(frame, () -> currentBroadcastRf(rf))) {
            throw new IOException("RF connection or APRS settings changed before submission");
        }
        packetCallback("TX monitor", () -> monitor.submittedBroadcast(AprsReceiver.decode(clock.instant(), rf.connection().transmitPort(), frame),
                rf.connection().protocol(), type));
    }

    private String transmitBulletin(String key, BroadcastStore.Outgoing entry, BroadcastRf rf) throws IOException {
        Instant last = entry.last();
        String status;
        try {
            if (rf == null) throw new IOException("Connect the selected RF transport and configure an APRS identity");
            submitBroadcast(rf, entry.bulletin().encode(rf.route()), entry.bulletin().kind().toString());
            last = clock.instant();
            bulletinSchedule.sent(key, entry.minutes(), last);
            status = "Submitted over RF · delivery unconfirmed";
        } catch (IOException failure) {
            status = "Submission failed · " + failure.getMessage();
        }
        broadcasts.outgoing(key, new BroadcastStore.Outgoing(entry.bulletin(), entry.minutes(), last, status));
        return status;
    }

    private void bulletinTick() {
        try {
            var rf = broadcastRf();
            var outgoing = broadcasts().outgoing();
            var due = bulletinSchedule.next(rf == null ? null : rf.connection(),
                    rf == null ? 0 : rf.generation(), outgoing, clock.instant());
            if (due != null) transmitBulletin(due, outgoing.get(due), rf);
        } catch (IOException | RuntimeException failure) {
            broadcastFailure(failure);
        }
    }

    private void broadcastFailure(Exception failure) {
        broadcastWarning = failure.getMessage();
        LOG.log(java.util.logging.Level.WARNING, "APRS broadcast operation failed", failure);
    }

    private String receiveBroadcast(PacketEvent packet, RfFrame frame, PositionBeacon.Content route) {
        var envelope = packet.messageEnvelope();
        if (envelope == null) return null;
        var bulletin = AprsBroadcast.bulletin(envelope);
        String to = envelope.addressee().toUpperCase(java.util.Locale.ROOT);
        if (bulletin == null) {
            var direct = packet.message();
            if (route != null && direct != null
                    && route.source().callsign().equals(direct.recipient().callsign())) return null;
            if (broadcastRestored && !Boolean.TRUE.equals(broadcasts().groups().get(to))) return null;
            if (route != null && route.source().equals(envelope.sender())) return "Ignored: local group echo";
        }
        if (!broadcastReceives.tryAcquire()) {
            broadcastWarning = "Incoming APRS broadcast storage queue is full";
            return broadcastWarning;
        }
        String transport = frame == null ? transportName() : frame.protocol();
        broadcastWorker.execute(() -> {
            try {
                if (bulletin == null) broadcasts.receiveGroup(envelope, packet.receivedAt());
                else broadcasts.receive(bulletin, envelope.sender().toString(), packet.receivedAt(), transport,
                        route == null || !route.source().equals(envelope.sender()));
            } catch (IOException | RuntimeException failure) {
                broadcastFailure(failure);
            } finally {
                broadcastReceives.release();
            }
        });
        return bulletin == null ? "Group message · no automatic acknowledgment" : "Bulletin received";
    }

    String objectStatus() { return objectStatus; }

    enum ObjectAction { CREATE, UPDATE, KILL, TRANSMIT }
    private record AutomaticAttempt(long revision) {}
    private RfTransport scheduledRf;
    private AprsIsClient scheduledInternet;
    private long scheduledRfSession;
    private long scheduledInternetSession;
    private long publicationEpoch;

    synchronized ObjectSettings objectSettings() { return objectSettings; }

    synchronized void configureObjects(ObjectSettings next) throws IOException {
        next.save(objectSettingsFile);
        if (objectSettings.automatic() != next.automatic() || !objectSettings.interval().equals(next.interval())) {
            objectSchedule.reset();
        }
        objectSettings = next;
    }

    synchronized List<PublishedObjects.Publication> visiblePublications(){
        return objectSettings.hideLocal()?List.of():publishedObjects();
    }

    synchronized List<PublishedObjects.Publication> publishedObjects() {
        var route = messageRoute();
        return route == null ? List.of() : publishedObjects.forSource(route.source());
    }

    synchronized List<PublishedObjects.Publication> allPublishedObjects() { return publishedObjects.all(); }

    synchronized Instant nextObjectTransmission(PublishedObjects.Publication publication) {
        var route = messageRoute();
        return route != null && route.source().equals(publication.packet().route().source())
                ? objectSchedule.next(publication.packet().name()) : null;
    }

    synchronized Instant nextObjectTransmission() {
        Instant next = null;
        for (var publication : publishedObjects()) {
            var due = objectSchedule.next(publication.packet().name());
            if (due != null && (next == null || due.isBefore(next))) next = due;
        }
        return next;
    }

    synchronized Instant lastObjectTransmission() {
        return publishedObjects().stream().map(PublishedObjects.Publication::submittedAt)
                .filter(java.util.Objects::nonNull).max(Instant::compareTo).orElse(null);
    }

    synchronized void setObjectAutomatic(PublishedObjects.Publication publication, boolean enabled) throws IOException {
        publishedObjects.setAutomatic(publication, enabled);
        var route = messageRoute();
        if (route != null && route.source().equals(publication.packet().route().source())) {
            objectSchedule.remove(publication.packet().name());
        }
        objectSchedule.refresh(client == null ? 0 : client.connectedSession(), clock.instant(),
                objectSettings, publishedObjects());
    }

    synchronized void setObjectInterval(PublishedObjects.Publication publication, Integer minutes) throws IOException {
        publishedObjects.setInterval(publication, minutes);
        var route = messageRoute();
        if (route != null && route.source().equals(publication.packet().route().source())) {
            objectSchedule.remove(publication.packet().name());
        }
    }

    synchronized void deleteReceived(EntityStore.Entity entity){ entities.forget(entity); }

    CompletableFuture<String> clearGroup(String group){
        return broadcastAction(()->{broadcasts.deleteGroupHistory(group);return "Local group history deleted";});
    }

    synchronized void deletePublication(PublishedObjects.Publication publication) throws IOException {
        if (objectPending) {
            throw new IllegalStateException("Wait for the current object submission");
        }
        publishedObjects.delete(publication);
        var packet = publication.packet();
        var route = messageRoute();
        if (route != null && route.source().equals(packet.route().source())) {
            objectSchedule.remove(packet.name());
        }
        entities.forgetObject(packet.route().source(), packet.name());
    }

    synchronized ObjectPacket objectPacket(String name, Coordinates point, Symbol symbol, String comment) {
        var route = beaconSettings.content();
        return new ObjectPacket(name, new PositionBeacon.Content(route.source(), route.destination(),
                route.path(), symbol, comment), point);
    }

    private synchronized void objectTick() {
        if (!active() || !running) {
            return;
        }
        long connectedSession = scheduledPublicationConnection();
        var now = clock.instant();
        objectSchedule.refresh(connectedSession, now, objectSettings, publishedObjects());
        if (objectPending || automaticPending) {
            return;
        }
        String name = objectSchedule.reserve(now);
        if (name == null) {
            return;
        }
        var connection = client;
        var plannedInternet = internet;
        var packet = reroute(publishedObjects.find(messageRoute().source(), name).packet());
        var attempt = new AutomaticAttempt(objectSchedule.revision());
        automaticPending = true;
        beaconWorker.execute(() -> {
            try {
                objectStatus = sendObject(connection, plannedInternet, packet, ObjectAction.TRANSMIT, attempt);
            } finally {
                synchronized (this) {
                    automaticPending = false;
                }
            }
        });
    }

    private ObjectPacket reroute(ObjectPacket packet) {
        return objectPacket(packet.name(), packet.position(), packet.route().symbol(), packet.route().comment());
    }

    synchronized CompletableFuture<String> submitObject(ObjectPacket packet, ObjectAction action) {
        var route = messageRoute();
        if (route == null || !route.source().equals(packet.route().source())) {
            throw new IllegalStateException("The configured APRS identity changed");
        }
        if (!publishedObjects.writable()) {
            throw new IllegalStateException("The published APRS object history is unavailable");
        }
        var current = publishedObjects.find(packet.route().source(), packet.name());
        boolean active = current != null && current.active();
        if (action == ObjectAction.KILL ? current == null : active == (action == ObjectAction.CREATE)) {
            throw new IllegalStateException("The object publication state changed. Reopen the editor.");
        }
        if (!active() || !running || objectPending) {
            throw new IllegalStateException("Object submission is unavailable or already pending");
        }
        if(action==ObjectAction.KILL && !packet.equals(current.packet()))
            throw new IllegalStateException("Object changed. Reopen the editor.");
        if (!publicationReady()) {
            throw new IllegalStateException("No publication transport available");
        }
        var frame = reroute(packet);
        objectPending = true;
        objectStatus = "Submitting " + packet.name() + "…";
        var connection = client;
        var plannedInternet = internet;
        return CompletableFuture.supplyAsync(() -> {
            try {
                String result = sendObject(connection, plannedInternet, frame, action, null);
                objectStatus = result;
                return result;
            } finally {
                synchronized (this) {
                    objectPending = false;
                }
            }
        }, beaconWorker);
    }

    private boolean publicationReady() {
        return client != null && client.connectedSession() != 0 || internet != null && internet.authorized();
    }

    private long scheduledPublicationConnection() {
        long rf = client == null ? 0 : client.connectedSession();
        long online = internet != null && internet.authorized() ? internet.state().session() : 0;
        boolean continuous = rf != 0 && client == scheduledRf && rf == scheduledRfSession
                || online != 0 && internet == scheduledInternet && online == scheduledInternetSession;
        scheduledRf = client;
        scheduledInternet = internet;
        scheduledRfSession = rf;
        scheduledInternetSession = online;
        if (rf == 0 && online == 0) return 0;
        if (!continuous) publicationEpoch++;
        return publicationEpoch;
    }

    private synchronized boolean mayPublish(ObjectPacket packet, ObjectAction action, AutomaticAttempt attempt) {
        var route = messageRoute();
        var current = publishedObjects.find(packet.route().source(), packet.name());
        boolean active = current != null && current.active();
        return active() && running && route != null && route.source().equals(packet.route().source())
                && (action == ObjectAction.KILL ? current != null
                        : action == ObjectAction.CREATE ? !active : active)
                && (attempt == null || objectSchedule.revision() == attempt.revision()
                        && objectSettings.automatic() && !objectPending && current != null && current.automatic());
    }

    private String sendObject(RfTransport connection, AprsIsClient plannedInternet, ObjectPacket packet, ObjectAction action, AutomaticAttempt attempt) {
        boolean live = action != ObjectAction.KILL;
        var sentAt = clock.instant();
        var wire = packet.encode(sentAt, live);
        AprsIsClient online;
        boolean internetRequested;
        synchronized (this) {
            online = plannedInternet;
            internetRequested = internetSettings.transmit();
        }
        var result = PublicationDispatch.send(connection == null || connection.status() != RfTransport.Status.CONNECTED ? null
                        : () -> connection.sendRawFrame(wire,
                                () -> currentRf(connection) && mayPublish(packet, action, attempt)),
                online == null ? null : () -> online.sendPublishedObject(packet, sentAt, live,
                        () -> active() && internet == online && mayPublish(packet, action, attempt)),
                internetRequested, internetWriter, online == null ? () -> {} : online::abortWrite);
        if (!result.submitted()) {
            return (live ? "" : "Kill not submitted. ") + result.detail();
        }
        synchronized (this) {
            var submittedAt = clock.instant();
            if (result.radio()) {
                packetCallback("TX monitor", () -> monitor.submitted(AprsReceiver.decode(submittedAt, connection.transmitPort(), wire),
                        action, connection.protocol()));
            }
            if (result.internet()) {
                var line = packet.route().source() + ">" + packet.route().destination()
                        + ",TCPIP*:" + packet.information(sentAt, live);
                packetCallback("TX monitor", () -> monitor.submitted(AprsReceiver.decodeTnc2(submittedAt, line), action, AprsIsClient.PROTOCOL));
            }
            var latest = publishedObjects.find(packet.route().source(), packet.name());
            if (attempt != null && (latest == null || !latest.active())) {
                return "An earlier object frame was already written. " + result.detail();
            }
            if(!live)objectSchedule.remove(packet.name());
            try {
                publishedObjects.record(packet, live, submittedAt, action == ObjectAction.TRANSMIT);
            } catch (IOException failure) {
                warn("Object publication history could not be saved", failure);
                return result.detail() + " · publication history could not be saved";
            }
            if (live) objectSchedule.submitted(packet.name(), submittedAt);
        }
        return result.detail() + " · delivery unconfirmed";
    }

    private synchronized boolean currentRf(RfTransport connection) {
        return active() && running && client == connection;
    }

    final MobileBeacon mobile=new MobileBeacon();
    volatile java.util.function.LongSupplier elapsed=()->System.nanoTime()/1000000L;
    volatile SmartBeaconing.Fix currentFix;
    private volatile long sourceGeneration;
    private long trackingSession;
    private void endTracking(){
        trackingSession++;
        sourceGeneration++;
        mobile.reset();
    }
    synchronized PositionBeacon.Coordinates livePosition(){
        var fix=currentFix;
        return fix!=null && fix.fresh(elapsed.getAsLong()) ? fix.position() : null;
    }
    synchronized void navigate(SmartBeaconing.Fix fix,MobileBeacon.Mode mode,SmartBeaconing profile,boolean manual){
        long now=elapsed.getAsLong();
        boolean valid=fix!=null && fix.fresh(now);
        currentFix=valid?fix:null;
        if(!valid)sourceGeneration++;
        if(!active() || !running)return;
        internetTick(valid?fix.position():null);
        boolean due=mobile.due(mode,profile,beaconSettings.intervalSeconds(),fix,now,publicationReady());
        if(manual && !valid)throw new IllegalStateException("Fresh GPS position required");
        if(manual && !publicationReady())throw new IllegalStateException("Connect RF or authorize APRS-IS transmission first");
        beaconDiagnostic=!publicationReady()?"No active publication link":!valid?"Fresh live GPS required":
                mode==MobileBeacon.Mode.SMART&&!fix.movingData()?"Speed unavailable":
                mode==MobileBeacon.Mode.MANUAL?"Manual only":!fix.courseValid()?"Interval only · course unavailable":"Waiting for interval or qualifying turn";
        if(valid && (manual||due)){
            String reason=manual?"Manual":mobile.reason(mode,profile,fix,now);
            beaconDiagnostic=reason;
            beacons.sendNow(fix.position(),link(reason));
        }
    }
    private BeaconScheduler.Link link(String reason) {
        RfTransport connection = client;
        AprsIsClient online = internet;
        boolean transmit = internetSettings.transmit();
        var submittedFix=currentFix;
        var session=trackingSession;
        var source=sourceGeneration;
        var configured=beaconSettings;
        return new BeaconScheduler.Link() {
            private String outcome;
            private boolean valid(){
                return active() && source==sourceGeneration && submittedFix!=null && submittedFix.fresh(elapsed.getAsLong())
                        && configured==beaconSettings;
            }

            @Override public boolean ready() {
                return connection != null && connection.status() == RfTransport.Status.CONNECTED
                        || online != null && online.authorized();
            }

            @Override public void submit(PositionBeacon original) throws IOException {
                var frame=original.withMotion(submittedFix.mph(),submittedFix.course());
                var result = PublicationDispatch.send(connection == null || connection.status() != RfTransport.Status.CONNECTED ? null
                                : () -> connection.sendRawFrame(frame.frame(), () -> valid() && currentRf(connection)),
                        online == null ? null : () -> online.sendBeacon(frame, () -> valid() && internet == online),
                        transmit, internetWriter, online == null ? () -> {} : online::abortWrite);
                var submittedAt = clock.instant();
                if (result.radio()) {
                    packetCallback("TX monitor", () -> monitor.submittedBeacon(AprsReceiver.decode(submittedAt, connection.transmitPort(), frame.frame()),
                            connection.protocol()));
                }
                if (result.internet()) {
                    var line = frame.content().source() + ">" + frame.content().destination()
                            + ",TCPIP*:" + frame.information();
                    packetCallback("TX monitor", () -> monitor.submittedBeacon(AprsReceiver.decodeTnc2(submittedAt, line), AprsIsClient.PROTOCOL));
                }
                if(result.submitted()){
                    synchronized(PluginSession.this){
                        if(session==trackingSession)mobile.submitted(elapsed.getAsLong(),submittedFix);
                    }
                    packetCallback("Local position",()->{
                        var event=result.radio()?AprsReceiver.decode(submittedAt,connection.transmitPort(),frame.frame()):
                                AprsReceiver.decodeTnc2(submittedAt,frame.content().source()+">"+frame.content().destination()+",TCPIP*:"+frame.information());
                        String via=result.radio()?connection.protocol()+(result.internet()?" + APRS-IS":""):"APRS-IS";
                        synchronized(PluginSession.this){
                            tx.add(event,via,reason);
                            stations.submitted(event);
                            reception.put(event.source(),"Submitted · "+via);
                        }
                        markerChanged.run();
                    });
                }
                outcome = result.detail() + " · delivery unconfirmed";
                if (!result.submitted()) throw new IOException(result.detail());
            }

            @Override public String result() { return outcome; }

            @Override public String unavailable() {
                return "RF: disconnected" + (transmit ? " · APRS-IS: unavailable or unauthorized" : "");
            }
        };
    }

    private void restartConnection() {
        if (internet == null || !internet.authorized()) {
            objectSchedule.reset();
        }
        long generation = ++connectionGeneration;
        if (client != null) {
            retire(client.readerThread());
            client.close();
            client = null;
        }
        deferredRf = active() && !readerAvailable();
        if (!active() || deferredRf) return;
        java.util.function.Consumer<RfFrame> receiver = frame -> receiveRf(generation, frame);
        client = switch (rfSettings.mode()) {
            case AGWPE -> manualRf ? new AgwpeTransport(settings.config(), receiver) : null;
            case KISS_TCP -> manualRf ? new KissTcpClient(rfSettings.kissConfig(), receiver) : null;
            case BLUETOOTH_KISS, BLE, USB -> manualRf ? devices.open(rfSettings,receiver) : null;
        };
        if (client != null) {
            client.connect();
        }
    }

    void receiveRf(long generation, RfFrame frame) {
        packetCallback("RF receive", () ->
                receivePacket(generation, AprsReceiver.decode(clock.instant(), frame.port(), frame.ax25()), frame));
    }

    // A failed packet must not kill the reader or turn a completed write into a retry.
    // Keep packet contents and credentials out of logs. Errors still propagate.
    static void packetCallback(String operation, Runnable callback) {
        try {
            callback.run();
        } catch (RuntimeException failure) {
            LOG.log(java.util.logging.Level.WARNING, operation + " failed: " + failure.getClass().getName());
        }
    }

    synchronized void receive(long generation, PacketEvent packet) {
        receive(generation, packet, null);
    }

    synchronized void receive(long generation, PacketEvent packet, AgwpeFrame frame) {
        var rf = frame == null ? null : new RfFrame(AgwpeTransport.PROTOCOL, frame.port(),
                frame.ax25Bytes(), frame.wireBytes());
        receivePacket(generation, packet, rf);
    }

    private synchronized void receivePacket(long generation, PacketEvent packet, RfFrame frame) {
        if (active() && running && generation == connectionGeneration) {
            acceptPacket(packet, frame, false);
        }
    }

    private final java.util.Map<Address,String> reception=new java.util.LinkedHashMap<>() {
        protected boolean removeEldestEntry(java.util.Map.Entry<Address,String> entry){return size()>20000;}
    };
    synchronized String receivedVia(Address address){return reception.getOrDefault(address,"Cached");}
    private void acceptPacket(PacketEvent packet, RfFrame frame, boolean fromInternet) {
        var route = messageRoute();
        String via=fromInternet?"APRS-IS":transportName();
        if(BeaconLog.position(packet)){
            monitor.receiveRf(packet,frame,monitor.diagnostics(via),null,route==null?null:route.source());
            if(route!=null && route.source().equals(packet.source()))return;
            var change=stations.accept(packet);
            if(change==StationRepository.Update.CREATED||change==StationRepository.Update.UPDATED){
                rx.add(packet,via,"Position");
                reception.put(packet.source(),via);
            }
            return;
        }
        if(packet.source()!=null && (route==null||!route.source().equals(packet.source())))reception.put(packet.source(),via);
        String decision = receiveBroadcast(packet, frame, route);
        entities.accept(packet);
        if (decision == null && packet.type() == PacketEvent.Type.MESSAGE) {
            try {
                decision = fromInternet ? messages.receiveInternet(packet, route) : messages.receive(packet, route);
            } catch (IOException failure) {
                decision = "Persistence failed: " + failure.getClass().getSimpleName();
                warn("APRS message could not be saved", failure);
            }
        }
        monitor.receiveRf(packet, frame, monitor.diagnostics(via), decision, route == null ? null : route.source());
        if(route==null||!route.source().equals(packet.source()))stations.accept(packet);
    }

    synchronized ConnectionSettings settings() { return settings; }
    PacketMonitor monitor() { return monitor; }
    synchronized List<Station> snapshots() {
        return stations.snapshots(true);
    }

    private long entityRevision = -1;
    private Instant entityTime;
    private Instant staleDeadline;
    private StationSettings entitySettings;
    private ObjectSettings mapSettings;
    private List<PublishedObjects.Publication> publicationSource;
    private List<EntityStore.Entity> displayedEntities;
    private List<EntityStore.Entity> mappedEntities;

    synchronized List<EntityStore.Entity> entities() {
        refreshEntities();
        return displayedEntities;
    }

    private void refreshEntities() {
        long revision = entities.revision();
        var now = clock.instant();
        var publications = publishedObjects.all();
        if (revision == entityRevision && entitySettings == stationSettings && mapSettings == objectSettings
                && publications == publicationSource && !now.isBefore(entityTime) && !now.isAfter(staleDeadline)) return;
        entityRevision = revision;
        entitySettings = stationSettings;
        mapSettings = objectSettings;
        publicationSource = publications;
        entityTime = now;
        staleDeadline = Instant.MAX;
        var current = entities.forDisplay();
        for (var entity : current) {
            var deadline = entity.packet().receivedAt().plus(stationSettings.staleAfter());
            if (!deadline.isBefore(now) && deadline.isBefore(staleDeadline)) staleDeadline = deadline;
        }
        mappedEntities = visibleMarkers();
        displayedEntities = current.stream().filter(entity -> !localObject(entity.packet()))
                .filter(entity -> stationSettings.showStaleList() || !staleEntity(entity)).collect(java.util.stream.Collectors.toUnmodifiableList());
    }

    synchronized boolean staleEntity(EntityStore.Entity entity) {
        return java.time.Duration.between(entity.packet().receivedAt(), clock.instant())
                .compareTo(stationSettings.staleAfter()) > 0;
    }

    synchronized PublishedObjects.Publication publication(EntityStore.Key key) {
        return key.localOwner() == null ? null : publishedObjects.find(key.localOwner(), key.name());
    }

    private boolean localObject(PacketEvent packet) {
        return packet.report() != null && packet.report().kind() == org.takx.aprs.core.AprsDecoder.Kind.OBJECT
                && publishedObjects.find(packet.source(), packet.report().entity().name()) != null;
    }

    synchronized List<EntityStore.Entity> mapEntities() {
        refreshEntities();
        return mappedEntities;
    }

    private List<EntityStore.Entity> visibleMarkers() {
        return entities.active().stream()
                .filter(entity -> !stationSettings.hideStaleMap() || !staleEntity(entity))
                .filter(entity -> !localObject(entity.packet()) || !objectSettings.hideLocal()
                        && publishedObjects.active(entity.source(), entity.key().name()))
                .collect(java.util.stream.Collectors.toUnmodifiableList());
    }

    Station findStation(Address address) {
        // Resolve against current repository state instead of the table or a captured marker snapshot.
        return stations.find(address).orElse(null);
    }

    java.time.Instant now() {
        return clock.instant();
    }

    synchronized int indicator(){
        if(client!=null)return switch(client.status()){
            case CONNECTED -> 2;
            case CONNECTING -> 1;
            default -> 0;
        };
        if(manualRf)return 1;
        return internetStatus().startsWith("Connected")?2:internetStatus().startsWith("Connecting")?1:0;
    }

    synchronized String status() {
        String connection = client == null ? "Stopped" : switch (client.status()) {
            case CONNECTING -> "Connecting";
            case CONNECTED -> "Connected";
            case RETRY_WAIT -> "Waiting to reconnect";
            case DISCONNECTED -> "Disconnected";
        };
        String error = client == null ? "" : client.lastError();
        if (!error.isEmpty()) {
            connection += " · " + error;
        }
        return warning.isEmpty() ? connection : connection + " · " + warning;
    }

    // Only periodic maintenance and final shutdown write snapshots. Never acquire
    // saveLock from a session-locked callback or hold the session across these writes.
    void persist() {
        synchronized (saveLock) {
            try{tx.save();rx.save();}catch(IOException e){warn("Beacon history save failed",e);}
            EntityStore.PendingSave pending;
            synchronized (this) {
                pending = entities.pendingSave();
                try {
                    // Retry failed operator writes under their original ordering lock.
                    publishedObjects.persist();
                } catch (IOException failure) {
                    warn("Published APRS objects could not be saved", failure);
                }
            }
            if (pending != null) {
                try {
                    entities.write(pending);
                    synchronized (this) { entities.saved(pending); }
                } catch (IOException failure) {
                    warn("APRS objects and items could not be saved", failure);
                }
            }
            long revision;
            List<Station> snapshot;
            synchronized (stations) {
                stations.expire();
                if (savedRevision == stations.revision()) return;
                snapshot = stations.snapshots(true);
                revision = stations.revision();
            }
            try {
                java.util.Map<Address,String> via;
                synchronized(this){via=new java.util.HashMap<>(reception);}
                store.save(snapshot,via);
                savedRevision = revision;
            } catch (IOException failure) {
                warn("Station cache could not be saved", failure);
            }
        }
    }

    private final java.util.concurrent.atomic.AtomicBoolean stopping = new java.util.concurrent.atomic.AtomicBoolean();
    private final CompletableFuture<Void> stopped = new CompletableFuture<>();
    private final java.util.ArrayList<Thread> retiring = new java.util.ArrayList<>();

    boolean active() { return !stopping.get(); }

    private void retire(Thread reader) {
        retiring.removeIf(thread -> !thread.isAlive());
        if (reader != null && reader.isAlive()) retiring.add(reader);
    }

    private boolean readerAvailable() {
        retiring.removeIf(thread -> !thread.isAlive());
        if (retiring.size() < 4) {
            if (WAITING_READERS.equals(warning)) warning = "";
            return true;
        }
        warning = WAITING_READERS;
        return false;
    }

    CompletableFuture<Void> stopAsync() {
        if (stopping.compareAndSet(false, true)) {
            var closer = new Thread(() -> {
                try {
                    finishClose();
                    stopped.complete(null);
                } catch (Throwable failure) {
                    LOG.log(java.util.logging.Level.SEVERE, "APRS shutdown incomplete", failure);
                    stopped.completeExceptionally(failure);
                }
            }, "aprs-shutdown");
            closer.setDaemon(true);
            closer.start();
        }
        return stopped;
    }

    @Override public void close() {
        var completion = stopAsync();

        try {
            completion.get(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
            LOG.log(java.util.logging.Level.WARNING, "APRS shutdown unfinished", failure);
        }
    }

    private void finishClose() throws InterruptedException {
        synchronized (this) {
            running = false;
            try { messages.cancelSession(); } catch (IOException ex) {warn("Cancel messages",ex);}
            connectionGeneration++;
            beacons.close();
            closeInternet();
            if (client != null) {
                retire(client.readerThread());
                client.close();
                client = null;
            }
            internetWriter.shutdownNow();
            beaconWorker.shutdown();
            messageWorker.shutdown();
            broadcastWorker.execute(bulletinSchedule::stopAll);
            broadcastWorker.shutdown();
            persistence.shutdown();
        }
        notifications.close();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        boolean complete = true;
        for (Thread reader : retiring) {
            reader.join(Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())));
            if (reader.isAlive()) {
                LOG.log(java.util.logging.Level.WARNING, "Still running: " + reader.getName());
                complete = false;
            }
        }
        retiring.clear();
        complete &= await("internet writer", internetWriter, deadline);
        complete &= await("beacons", beaconWorker, deadline);
        complete &= await("messages", messageWorker, deadline);
        complete &= await("broadcasts", broadcastWorker, deadline);
        complete &= await("persistence", persistence, deadline);

        persist();
        if (!complete) throw new IllegalStateException("APRS workers still running after shutdown deadline");
    }

    static boolean await(String name, java.util.concurrent.ExecutorService worker, long deadline)
            throws InterruptedException {
        if (worker.awaitTermination(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) return true;
        LOG.log(java.util.logging.Level.WARNING, "APRS worker still running: " + name);
        return false;
    }

    private void warn(String message, IOException failure) {
        warning = message;
        LOG.log(java.util.logging.Level.WARNING, message, failure);
    }
}
