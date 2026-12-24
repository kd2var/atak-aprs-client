"""Adapt only test fixtures for shell ART. The candidate supplies every production class."""
from pathlib import Path
import re, sys
root, out = map(Path, sys.argv[1:])
for file in sorted(root.glob('*/*Test.java')):
    text = file.read_text()
    name = file.stem
    text = re.sub(r'import (java.util.HexFormat|java.awt.Container|javax.swing.\w+|javax.imageio.ImageIO);', '', text)
    text = re.sub(r'    private static final HexFormat HEX = .*;', '', text)
    text = re.sub(r'(?:java.util.)?HexFormat\.of\(\)|\bHEX\b', 'org.takx.aprs.Hex', text)
    text = re.sub(r'"(.)"\.repeat\(([0-9]+)\)', r'String.join("",java.util.Collections.nCopies(\2,"\1"))', text)
    text = text.replace('.toList()', '.collect(java.util.stream.Collectors.toList())')
    text = re.sub(r'output.writeBytes\((.*)\);', r'byte[] bytes = \1; output.write(bytes,0,bytes.length);', text)
    text = text.replace('output.toString(StandardCharsets.US_ASCII)', 'new String(output.toByteArray(),StandardCharsets.US_ASCII)')
    text = text.replace('socket.writes().lines()', 'new java.io.BufferedReader(new java.io.StringReader(socket.writes())).lines()')
    text = text.replace('socket.getInputStream().readNBytes(36)', 'readHeader(socket)')
    if name == 'AgwpeClientTest':
        text = text.rstrip()[:-1]+"""
    static byte[] readHeader(Socket socket) throws Exception {
        byte[] bytes=new byte[36];
        new java.io.DataInputStream(socket.getInputStream()).readFully(bytes);
        return bytes;
    }
}"""
    text = text.replace('new PrintWriter(peer.getOutputStream(),true,StandardCharsets.US_ASCII)',
                        'new PrintWriter(new OutputStreamWriter(peer.getOutputStream(),StandardCharsets.US_ASCII),true)')
    text = re.sub(r'Files.writeString\(file, (.*)\);',r'Files.write(file,(\1).getBytes(java.nio.charset.StandardCharsets.UTF_8));',text)
    # Only classfile and Java2D-specific tests stay on the desktop.
    if name == 'MobileSessionTest':
        text = text[:text.index('    @Test public void sessionHasNoDesktop')] + text[text.index('    @Test public void stopDrops'):]
    if name == 'Phase4DataTest':
        text = text[:text.index('    @Test\n    public void loadsOriginal')] + text[text.index('    @Test\n    public void keepsAnd'):]
        text = text[:text.index('    private static int[] pixels')]+'}'
    if name in ('MessageServiceTest','MessagingCompatibilityTest'):
        text = re.sub(r'    private static (?:javax.swing.)?JTextArea findHistory.*?(?=    private static final class RecordingLink)', '', text, flags=re.S)
        text = re.sub(r'(?:javax.swing.)?SwingUtilities.invokeAndWait\(\(\) -> \{(.*?)\n +\}\);',r'{\1\n}',text,flags=re.S)
        text = text.replace('new javax.swing.JTextArea(', '(').replace('history.getText()', 'history')
    (out/file.name).write_text(text)
    print('org.takx.aprs.'+file.parent.name+'.'+name)
