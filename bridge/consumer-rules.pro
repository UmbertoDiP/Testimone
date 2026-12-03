# Testimone Bridge: il provider e i punti di ingresso restano raggiungibili dal runtime privilegiato.
-keep class com.genoma.testimone.bridge.provider.BridgeProvider { *; }
-keep class com.genoma.testimone.bridge.starter.ServiceStarter { *; }
