package android.content.res;
public class AssetManager { final String root; public AssetManager(String r){root=r;} public java.io.InputStream open(String f)throws java.io.IOException{return new java.io.FileInputStream(root+"/"+f);} }
