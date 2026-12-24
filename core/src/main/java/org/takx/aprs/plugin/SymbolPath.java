package org.takx.aprs.plugin;

import java.util.Locale;
import org.takx.aprs.core.AprsDecoder.Symbol;

final class SymbolPath {
    static final String SET="57dd294e-5d22-45cc-a085-5184c6c52128";
    static final String LEGACY="9c9f2b11-0d60-4f6c-a001-aprsiconset";
    static final String IMPORT=LEGACY+"-v3";
    static String group(Symbol s){return s.table()=='/'?"table0":"table1";}
    static String file(Symbol s){return String.format(Locale.ROOT,"symbol_%02d.png",s.code()-'!');}
    static String name(Symbol s){return group(s)+"_"+(s.overlay()==null?"":s.overlay()+"_")+file(s);}
    static Symbol parse(String path){
        if(path==null)return null;
        String[] p=path.split("/",-1);
        if(p.length!=3||!(SET.equals(p[0])||IMPORT.equals(p[0])||LEGACY.equals(p[0])))return null;
        if(!p[1].equals("table0")&&!p[1].equals("table1"))return null;
        char table=p[1].equals("table0")?'/':'\\';
        String name=p[2];
        if(LEGACY.equals(p[0]))name=p[1]+"_"+name;
        if(!name.startsWith(p[1]+"_"))return null;
        String part=name.substring(7);
        Character overlay=null;
        if(table!='/' && SET.equals(p[0]) && part.matches("[A-Z0-9]_symbol_[0-9]{2}\\.png")){
            overlay=part.charAt(0);part=part.substring(2);
        }
        if(!part.matches("symbol_[0-9]{2}\\.png"))return null;
        int slot=Integer.parseInt(part.substring(7,9));
        return slot>=94?null:new Symbol(table,(char)(33+slot),overlay,overlay==null?table:overlay);
    }
}
