package kr.priceit.clickpulse;

import android.view.accessibility.AccessibilityNodeInfo;
import android.os.Bundle;
import android.graphics.Rect;
import android.text.InputType;
import java.util.*;
import static kr.priceit.clickpulse.Failure.Reason.*;

/** Bounded local snapshot. Never exported or persisted. */
final class AgentScreen {
    static final class Item {
        final AccessibilityNodeInfo node;
        final String text, desc, id, hint;
        final boolean edit, click, empty;
        final int window;
        final Rect bounds=new Rect();
        Item(AccessibilityNodeInfo n) {
            node=n;
            n.getBoundsInScreen(bounds);
            text=clean(n.getText());
            desc=clean(n.getContentDescription());
            hint=clean(n.getHintText());
            id=clean(n.getViewIdResourceName()).replaceFirst("^.*/","");
            edit=n.isEditable();
            click=n.isClickable();
            empty=text.isEmpty() || n.isShowingHintText();
            window=n.getWindowId();
        }
        String label() { return (text+" "+desc+" "+hint+" "+id).trim(); }
        /** What the screen calls this field or button, without what someone typed into it. */
        String name() { return edit ? hint+" "+desc+" "+id+" "+(empty?text:"") : text.isEmpty()?desc:text; }
        boolean search() { return AgentRules.searchField(hint+" "+desc+" "+(empty?text:""),id); }
        String key() { return window+"|"+bounds+"|"+id+"|"+text+"|"+desc+"|"+hint+"|"+empty+"|"+edit+"|"+click; }
        boolean current(String pkg) {
            return node.refresh() && node.isVisibleToUser() && node.isEnabled()
                && pkg.equals(clean(node.getPackageName())) && !node.isPassword() && !node.isCheckable()
                && key().equals(new Item(node).key());
        }
        boolean replyField() {
            String name=label().toLowerCase(Locale.ROOT);
            return name.matches(".*(메시지|문자|답장|message|reply|compose|body|mms|sms).*")
                    && !name.matches(".*(수신자|받는|제목|recipient|subject|title|address|phone|contact).*");
        }
        boolean safeField(boolean search) {
            if (!edit || !node.isEnabled() || !empty || search()!=search) return false;
            int input=node.getInputType();
            if ((input&InputType.TYPE_MASK_CLASS)!=InputType.TYPE_CLASS_TEXT) return false;
            int v=input&InputType.TYPE_MASK_VARIATION;
            if (v!=InputType.TYPE_TEXT_VARIATION_NORMAL && v!=InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE &&
                    v!=InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE && v!=InputType.TYPE_TEXT_VARIATION_FILTER) return false;
            return search || label().toLowerCase(Locale.ROOT).matches(".*(메시지|본문|내용|메모|제목|답장|message|compose|body|note|title|draft|reply).*");
        }
    }
    final List<Item> items=new ArrayList<>();
    final int window;
    final String pkg;
    private int count;
    private AgentScreen(String pkg,int window) { this.pkg=pkg; this.window=window; }
    static String clean(CharSequence v) {
        return v==null?"":v.toString().replaceAll("[\\s\\u00a0\\u200b-\\u200f\\ufeff]+"," ").trim();
    }
    /** The selected app is in front. Nothing on the screen is read. */
    static AccessibilityNodeInfo front(PhoneService service,String pkg) throws Failure {
        // The service listens only for window changes, so cached text can be old. Read the live screen.
        if (android.os.Build.VERSION.SDK_INT>=33) service.clearCache();
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if (root==null || !pkg.equals(clean(root.getPackageName()))) throw new Failure(CHANGED);
        return root;
    }
    static AgentScreen read(PhoneService service,String pkg) throws Failure {
        AccessibilityNodeInfo root=front(service,pkg);
        AgentScreen result=new AgentScreen(pkg,root.getWindowId());
        result.walk(root,0);
        return result;
    }
    private void walk(AccessibilityNodeInfo node,int depth) throws Failure {
        if (node==null) return;
        if (++count>500 || depth>48 || !pkg.equals(clean(node.getPackageName())) ||
            node.getWindowId()!=window || node.isPassword()) throw new Failure(UNSAFE);
        if (clean(node.getClassName()).endsWith("WebView")) throw new Failure(UNSAFE);
        Rect bounds=new Rect();
        node.getBoundsInScreen(bounds);
        // A Compose wrapper can report "not visible" while the field inside it is visible, so always look inside.
        if (node.isVisibleToUser() && !bounds.isEmpty()) add(new Item(node));
        for (int i=0;i<node.getChildCount();i++) walk(node.getChild(i),depth+1);
    }
    private void add(Item item) throws Failure {
        if (AgentRules.lockedScreen(item.name(),item.edit)) throw new Failure(MANUAL);
        if (item.edit || item.click || !item.text.isEmpty() || !item.desc.isEmpty()) items.add(item);
    }
    List<Item> rows() {
        List<Item> list=new ArrayList<>();
        for (Item it:items) if (!it.edit && !it.text.isEmpty() && it.text.length()<=100 &&
                !Command.rowTopic(it.text,it.desc,it.id).isEmpty()) list.add(it);
        return list;
    }
    List<String> topics() {
        List<String> out=new ArrayList<>();
        for (Item it:rows()) out.add(Command.rowTopic(it.text,it.desc,it.id));
        return out;
    }
    Item field(boolean search) throws Failure {
        Item match=null;
        for (Item item:items) if (item.safeField(search)) {
            if (match!=null) throw new Failure(FIELD);
            match=item;
        }
        return match;
    }
    /** Someone already wrote in the message box. It is never overwritten. */
    boolean drafted() {
        for (Item item:items) if (item.edit && !item.empty && item.replyField()) return true;
        return false;
    }
    Item searchButton() throws Failure {
        Item found=null;
        for (Item item:items) {
            String title=item.desc.isEmpty()?item.text:item.desc;
            boolean icon=title.matches("(?i)검색|검색하기|찾기|search|find") && item.node.getChildCount()==0;
            // Some apps show a search box that opens the real one when tapped. Tapping a text box submits nothing.
            boolean box=item.search() && item.empty && clean(item.node.getClassName()).endsWith("EditText");
            if (!item.click || item.edit || !(icon || box) || AgentRules.finalButton(item.label(),false)) continue;
            if (found!=null) throw new Failure(FIELD);
            found=item;
        }
        return found;
    }
    void enter(Item it,String value,boolean search) throws Failure {
        if (!it.current(pkg) || !it.safeField(search)) throw new Failure(CHANGED);
        Bundle data=new Bundle();
        data.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
        if (!it.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,data)) throw new Failure(FIELD);
    }
    boolean filled(Item original,String expected) {
        for (Item old:items) if (old.window==original.window && old.node.equals(original.node) && old.node.refresh()) {
            Item it=new Item(old.node);
            if (it.edit && it.id.equals(original.id) && !it.empty && it.text.equals(clean(expected))) return true;
        }
        return false;
    }
    Item digit(String key) throws Failure {
        Item match=null;
        for (Item it:items) {
            if (!it.click || it.edit || it.node.getChildCount()!=0 || AgentRules.finalButton(it.label(),false)) continue;
            String button=it.text.isEmpty()?it.desc:it.text;
            button=button.replace('×','*').replace('−','-');
            if ("C".equals(key) && button.equals("AC")) button="C";
            if (!button.equals(key)) continue;
            if (match!=null) throw new Failure(UNSAFE);
            match=it;
        }
        if (match==null) throw new Failure(READ);
        return match;
    }
    String formula(boolean result) throws Failure {
        String value=null;
        for (Item it:items) {
            if (!it.id.matches(result?"(?i).*(result|answer|preview).*":"(?i).*(formula|expression|input|edittext).*")) continue;
            if (it.node.isShowingHintText()) continue;
            String next=AgentRules.formula(it.text);
            if (next.isEmpty()) continue;
            if (value!=null && !value.equals(next)) throw new Failure(READ);
            value=next;
        }
        return value==null?"":value;
    }
}
