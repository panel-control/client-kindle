package org.json.simple.parser;

/** Compile-only stand-in (NOT packaged). On the device the jailbreak back-end supplies the real, patched class. */
public class ParseException extends Exception {
    public ParseException(int errorType, int errorOffset, Object unexpectedObject) {}
    public void setUnexpectedObject(Object o) {}
    public Object getUnexpectedObject() { return null; }
}
