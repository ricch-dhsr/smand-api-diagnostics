package main.java.net.osmand.osmandapidemo

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale

/** Loads a short-lived, immutable in-memory search view only. Never invokes editor writes. */
internal object CombinedSearchCatalog {
    data class Catalog(val known: List<OfflineSearchRules.Entry>, val gis: List<OfflineSearchRules.Entry>, val description: String)
    fun load(file: File): Catalog {
        require(file.isFile && file.canRead()) { "Database unavailable" }
        val db=SQLiteDatabase.openDatabase(file.absolutePath,null,SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
        try {
            fun exists(name:String)=db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",arrayOf(name)).use { it.moveToFirst() }
            require(!exists("manual_integration_fixture")) { "Test fixtures are not supported" }
            require(exists("locations") && exists("aliases") && exists("massgis")) { "Not a compatible production database snapshot" }
            val known=ArrayList<OfflineSearchRules.Entry>()
            val gis=ArrayList<OfflineSearchRules.Entry>()
            val aliases=ArrayList<String>()
            var previous=-1L
            var address=""
            var key=""
            var lat=0.0
            var lon=0.0
            var detail=""
            fun finishKnown(){
                if(previous>0 && OfflineSearchRules.valid(lat,lon) && address.isNotBlank())
                    known.add(OfflineSearchRules.Entry(OfflineSearchRules.KNOWN,previous,address,detail,lat,lon,listOf(key)+aliases))
            }
            db.rawQuery("SELECT l.id,l.address,l.lookup_key,l.lat,l.lon,l.verified_date,a.alias FROM locations l LEFT JOIN aliases a ON a.location_id=l.id ORDER BY l.id",null).use { c ->
                while(c.moveToNext()){
                    if(Thread.currentThread().isInterrupted)throw InterruptedException()
                    val id=c.getLong(0)
                    if(id!=previous){
                        finishKnown()
                        aliases.clear()
                        previous=id
                        address=c.getString(1).orEmpty();key=c.getString(2).orEmpty()
                        lat=if(c.isNull(3))Double.NaN else c.getDouble(3);lon=if(c.isNull(4))Double.NaN else c.getDouble(4)
                        detail="ID #"+id+(c.getString(5)?.takeIf{it.isNotBlank()}?.let{" • verified "+it}?:"")
                    }
                    c.getString(6)?.takeIf{it.isNotBlank()}?.let{aliases.add(it)}
                }
                finishKnown()
            }
            fun name(s:String)=MassGisDisplayName.format(s)
            db.rawQuery("SELECT id,number,street,unit,site,town,community,zip,point_type,lat,lon,lookup_key FROM massgis",null).use { c ->
                while(c.moveToNext()){
                    if(Thread.currentThread().isInterrupted)throw InterruptedException()
                    if(c.isNull(9)||c.isNull(10))continue
                    val a=c.getDouble(9);val b=c.getDouble(10)
                    if(!OfflineSearchRules.valid(a,b))continue
                    val number=c.getString(1).orEmpty();val street=name(c.getString(2).orEmpty())
                    val unit=c.getString(3).orEmpty();val site=name(c.getString(4).orEmpty())
                    val town=name(c.getString(5).orEmpty());val community=name(c.getString(6).orEmpty())
                    val zip=c.getString(7).orEmpty()
                    if(street.isBlank()||number.isBlank())continue
                    val isPark=site.uppercase(Locale.US).let{it=="LEISURE WOODS"||it.contains("RIVER BEND")}
                    val qualifier=if(unit.isBlank())"" else " "+(if(isPark)"Lot " else "Unit ")+unit
                    val label="$number $street$qualifier, $town, MA $zip".trim()
                    val alternative=mutableListOf("$number $street $unit $site $town $community $zip",c.getString(11).orEmpty())
                    if(site.isNotBlank() && unit.isNotBlank()){
                        alternative.add("$unit $site $town $community")
                        alternative.add("$site Lot $unit $town")
                        alternative.add("$site Unit $unit $town")
                        // The shipped street/unit label remains the authoritative MassGIS text.
                        alternative.add("$number $street Lot $unit $town")
                        alternative.add("$number $street Unit $unit $town")
                    }
                    val detail="MassGIS #"+c.getLong(0)+" • "+c.getString(8).orEmpty()+(if(site.isNotBlank())" • "+site else "")
                    gis.add(OfflineSearchRules.Entry(OfflineSearchRules.MASSGIS,c.getLong(0),label,detail,a,b,alternative))
                }
            }
            return Catalog(known,gis,"")
        } finally { db.close() }
    }
}
