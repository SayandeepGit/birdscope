package com.birdscope.app;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.*;
import java.util.*;

final class Journal {
    final SQLiteDatabase db;
    Journal(SQLiteDatabase db) {
        this.db=db;
        db.execSQL("CREATE TABLE IF NOT EXISTS entries (name TEXT, sci TEXT, taxon TEXT, stamp TEXT, site TEXT, radius TEXT, notes TEXT, UNIQUE(sci,stamp,site))");
    }
    void add(String... fields) {
        db.execSQL("INSERT OR IGNORE INTO entries VALUES (?,?,?,?,?,?,?)",fields);
    }
    Cursor rows(){
        return db.rawQuery("SELECT *,rowid FROM entries ORDER BY stamp DESC,rowid DESC", null);
    }
    void write(OutputStream target) throws IOException {
        try(Writer out=new BufferedWriter(new OutputStreamWriter(target,"UTF-8"));Cursor c=rows()){
            out.write("\ufeffCommon name,Scientific name,iNaturalist taxon ID,Marked at (UTC),Search area,Radius (km),Notes\r\n");
            while(c.moveToNext()){
                for(int i=0;i<7;i++){
                    String v=c.getString(i);
                    if(v.matches("(?s)^[=+@\\-\\t\\r].*")) v="'"+v;
                    out.write((i==0?"":",")+"\""+v.replace("\"","\"\"")+"\"");
                }
                out.write("\r\n");
            }
        }
    }
    void read(InputStream source) throws IOException {
        db.beginTransaction();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(source,"UTF-8"))){
            List<String> fields=new ArrayList<>();
            StringBuilder value=new StringBuilder();
            boolean quoted=false, header=true;
            int n=0;
            for(int ch;(ch=in.read())!=-1;){
                if(++n>8000000) throw new IOException();
                if(ch==0xfeff && n==1) continue;
                if(ch=='"'){
                    in.mark(1);
                    if(quoted && in.read()=='"') value.append('"');
                    else {in.reset(); quoted=!quoted;}
                } else if(!quoted && (ch==','||ch=='\n')){
                    fields.add(value.toString());
                    value.setLength(0);
                    if(ch=='\n'){
                        if(fields.size()>1) consume(fields,header);
                        header=false;
                        fields.clear();
                    }
                } else if(ch!='\r') value.append((char)ch);
            }
            if(quoted||n==0) throw new IOException();
            if(!fields.isEmpty()||value.length()>0){
                fields.add(value.toString());
                consume(fields,header);
            } else if(header) throw new IOException();
            db.setTransactionSuccessful();
        } finally {db.endTransaction();}
    }
    void consume(List<String> row,boolean header) throws IOException {
        if(row.size()<6||row.size()>7) throw new IOException();
        if(header){
            if(!row.get(0).equalsIgnoreCase("Common name")||!row.get(1).equalsIgnoreCase("Scientific name")) throw new IOException();
            return;
        }
        if(row.size()==6) row.add("");
        for(int i=0;i<7;i++) row.set(i,row.get(i).replaceFirst("^'(?=[=+@\\-\\t\\r])",""));
        add(row.toArray(new String[7]));
    }
}