package org.takx.aprs;

public final class Hex {
    private static final String DIGITS = "0123456789abcdef";
    public static String formatHex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length*2);
        for(byte b:bytes) result.append(DIGITS.charAt((b&255)>>>4)).append(DIGITS.charAt(b&15));
        return result.toString();
    }
    public static byte[] parseHex(String text) {
        if ((text.length()&1)!=0) throw new IllegalArgumentException("Incomplete byte");
        byte[] result=new byte[text.length()/2];
        for (int i=0;i<result.length;i++){
            int hi=Character.digit(text.charAt(2*i),16), lo=Character.digit(text.charAt(2*i+1),16);
            if(hi<0||lo<0) throw new IllegalArgumentException("Invalid hex");
            result[i]=(byte)(hi*16+lo);
        }
        return result;
    }
}
