package com.example.craftassistant.storage;
import org.junit.jupiter.api.Test;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;
class TimedCacheTest{
 @Test void expiresAndRefreshes(){var now=new AtomicLong(100);var c=new TimedCache<String,String>(now::get);c.put("a","old");now.addAndGet(TimedCache.TTL_MS-1);assertEquals("old",c.get("a"));c.put("a","new");now.incrementAndGet();assertEquals("new",c.get("a"));now.addAndGet(TimedCache.TTL_MS);assertNull(c.get("a"));assertEquals(0,c.size());}
 @Test void reset(){var c=new TimedCache<String,Integer>(()->100L);c.put("a",1);c.remove("a");assertNull(c.get("a"));c.put("b",2);c.clear();assertEquals(0,c.size());}
}