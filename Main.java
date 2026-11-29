import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

public class Main {
    static class Food {
        int id; String name, description, category; int price;
        Food(int id, String name, String description, String category, int price) {
            this.id=id; this.name=name; this.description=description; this.category=category; this.price=price;
        }
    }
    static class Order {
        int id; String name, phone, address, items; int total; String date;
        Order(int id, String name, String phone, String address, String items, int total) {
            this.id=id; this.name=name; this.phone=phone; this.address=address;
            this.items=items; this.total=total; this.date=LocalDateTime.now().toString().replace('T',' ');
        }
    }
    static final List<Food> MENU = List.of(
        new Food(1,"Margherita Pizza","Classic cheese pizza with tomato sauce","Pizza",179),
        new Food(2,"Veg Burger","Crispy vegetable patty with fresh vegetables","Burger",99),
        new Food(3,"Paneer Pizza","Pizza topped with paneer and capsicum","Pizza",229),
        new Food(4,"French Fries","Golden and crispy potato fries","Snacks",79),
        new Food(5,"Veg Fried Rice","Fried rice with mixed vegetables","Meals",139),
        new Food(6,"Cold Coffee","Chilled coffee drink","Drinks",89)
    );
    static final Map<String, Map<Integer,Integer>> CARTS = new ConcurrentHashMap<>();
    static final List<Order> ORDERS = Collections.synchronizedList(new ArrayList<>());
    static int nextOrderId = 1001;

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT","8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0",port),0);
        server.createContext("/", Main::handle);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        System.out.println("Foodie is running on port " + port);
    }

    static void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        Map<String,String> q = parse(ex.getRequestURI().getRawQuery());
        String session = cookie(ex,"FOODIE_ID");
        boolean newSession = session == null;
        if (newSession) session = UUID.randomUUID().toString();
        Map<Integer,Integer> cart = CARTS.computeIfAbsent(session,k -> new ConcurrentHashMap<>());
        String response;
        int status = 200;

        try {
            if (path.equals("/add") && ex.getRequestMethod().equals("POST")) {
                int id = Integer.parseInt(q.getOrDefault("id","0"));
                if (findFood(id)!=null) cart.merge(id,1,Integer::sum);
                redirect(ex,"/");
                return;
            } else if (path.equals("/remove") && ex.getRequestMethod().equals("POST")) {
                cart.remove(Integer.parseInt(q.getOrDefault("id","0")));
                redirect(ex,"/cart");
                return;
            } else if (path.equals("/update") && ex.getRequestMethod().equals("POST")) {
                int id=Integer.parseInt(q.getOrDefault("id","0"));
                int qty=Integer.parseInt(q.getOrDefault("qty","0"));
                if(qty<=0) cart.remove(id); else if(findFood(id)!=null) cart.put(id,Math.min(qty,99));
                redirect(ex,"/cart");
                return;
            } else if (path.equals("/checkout")) {
                if(cart.isEmpty()) { redirect(ex,"/cart"); return; }
                response=checkoutPage(cart,"");
            } else if (path.equals("/place") && ex.getRequestMethod().equals("POST")) {
                Map<String,String> form=parse(new String(ex.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                String name=form.getOrDefault("name","").trim();
                String phone=form.getOrDefault("phone","").trim();
                String address=form.getOrDefault("address","").trim();
                if(name.isEmpty() || address.isEmpty() || !phone.matches("[0-9]{10}")) {
                    response=checkoutPage(cart,"Please enter your name, a valid 10-digit phone number and address.");
                } else if(cart.isEmpty()) {
                    redirect(ex,"/cart"); return;
                } else {
                    StringBuilder items=new StringBuilder(); int total=0;
                    for(var entry:cart.entrySet()) {
                        Food f=findFood(entry.getKey());
                        if(f!=null) { items.append(f.name).append(" x ").append(entry.getValue()).append(", ");
                            total += f.price*entry.getValue(); }
                    }
                    Order order=new Order(nextOrderId++,name,phone,address,items.toString(),total);
                    ORDERS.add(order); cart.clear();
                    response=successPage(order);
                }
            } else if (path.equals("/cart")) {
                response=cartPage(cart);
            } else if (path.equals("/orders")) {
                response=ordersPage();
            } else {
                response=homePage(cart);
            }
        } catch(Exception e) {
            status=400;
            response=layout("Something went wrong","<section class='panel'><h2>Unable to process that request</h2><p>Please go back and try again.</p><a class='btn' href='/'>Home</a></section>",cart.size());
        }
        byte[] bytes=response.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type","text/html; charset=UTF-8");
        ex.getResponseHeaders().set("X-Content-Type-Options","nosniff");
        if(newSession) ex.getResponseHeaders().add("Set-Cookie","FOODIE_ID="+session+"; Path=/; HttpOnly; SameSite=Lax");
        ex.sendResponseHeaders(status,bytes.length);
        try(OutputStream os=ex.getResponseBody()){os.write(bytes);}
    }

    static Food findFood(int id){ return MENU.stream().filter(f->f.id==id).findFirst().orElse(null); }
    static String cookie(HttpExchange ex,String name) {
        String c=ex.getRequestHeaders().getFirst("Cookie");
        if(c==null)return null;
        for(String p:c.split(";")) { String[] a=p.trim().split("=",2); if(a.length==2 && a[0].equals(name))return a[1]; }
        return null;
    }
    static Map<String,String> parse(String raw) {
        Map<String,String> m=new HashMap<>();
        if(raw==null || raw.isEmpty())return m;
        for(String part:raw.split("&")) {
            String[] a=part.split("=",2);
            m.put(URLDecoder.decode(a[0],StandardCharsets.UTF_8),
                  a.length>1?URLDecoder.decode(a[1],StandardCharsets.UTF_8):"");
        }
        return m;
    }
    static void redirect(HttpExchange ex,String where)throws IOException {
        ex.getResponseHeaders().set("Location",where); ex.sendResponseHeaders(303,-1); ex.close();
    }
    static int total(Map<Integer,Integer> cart) {
        int n=0; for(var e:cart.entrySet()){Food f=findFood(e.getKey());if(f!=null)n+=f.price*e.getValue();} return n;
    }
    static String money(int n){return "₹"+n;}
    static String esc(String s) {
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("'","&#39;");
    }
    static String layout(String title,String body,int cartCount) {
        return "<!doctype html><html lang='en'><head><meta charset='UTF-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"+
        "<title>"+title+" | Foodie</title><style>"+
        "*{box-sizing:border-box}body{margin:0;font-family:Arial,sans-serif;background:#fffaf5;color:#292522}header{background:#fff;padding:18px 7%;display:flex;justify-content:space-between;align-items:center;box-shadow:0 2px 12px #0001}.brand{font-size:24px;font-weight:bold;color:#e85d2a}nav{display:flex;gap:20px}a{color:#42352e;text-decoration:none;font-weight:bold}a:hover{color:#e85d2a}.hero{padding:52px 7%;text-align:center;background:linear-gradient(110deg,#fff0e5,#ffe0c9)}.hero h1{font-size:38px;margin:0 0 10px}.hero p{color:#705f54}main{max-width:1100px;margin:35px auto;padding:0 22px}.menu{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:20px}.card,.panel{background:#fff;border:1px solid #f0e5dc;border-radius:14px;padding:20px;box-shadow:0 5px 18px #5a32100b}.emoji{font-size:44px}.card p,.muted{color:#766b64;min-height:38px}.bottom{display:flex;justify-content:space-between;align-items:center;margin-top:16px}.price{font-size:19px;color:#d94d20;font-weight:bold}.btn,button{border:0;border-radius:8px;background:#e85d2a;color:#fff;padding:11px 16px;font-weight:bold;cursor:pointer;display:inline-block}.btn:hover,button:hover{background:#c9481c;color:white}.danger{background:#a83d32}.small{padding:8px 10px;font-size:12px}table{width:100%;border-collapse:collapse}th,td{text-align:left;padding:12px 8px;border-bottom:1px solid #eee}th{color:#78675d}.inline{display:flex;gap:6px;align-items:center}.inline input{width:65px;padding:8px}.total{text-align:right;margin:24px 0}.form{display:flex;flex-direction:column;gap:10px;max-width:560px}.form input,.form textarea{padding:12px;border:1px solid #dfd5ce;border-radius:8px;font:inherit}.wide{width:100%;margin-top:10px}.error{color:#b42318}.success{text-align:center;padding:42px}.big{font-size:50px}.empty{text-align:center;padding:40px}.muted{min-height:0}@media(max-width:650px){header{padding:15px 4%;flex-wrap:wrap;gap:12px}nav{gap:12px;font-size:13px}.hero h1{font-size:29px}table{font-size:12px}th,td{padding:8px 4px}}"+
        "</style></head><body><header><div class='brand'>🍽️ Foodie</div><nav><a href='/'>Home</a><a href='/cart'>Cart ("+cartCount+")</a><a href='/orders'>Orders</a></nav></header>"+body+"</body></html>";
    }
    static String homePage(Map<Integer,Integer> cart) {
        StringBuilder b=new StringBuilder("<section class='hero'><h1>Good food. Good mood.</h1><p>Choose your favourite food and order it online.</p></section><main><h2>Our Menu</h2><div class='menu'>");
        for(Food f:MENU) b.append("<article class='card'><div class='emoji'>").append(f.category.equals("Pizza")?"🍕":f.category.equals("Burger")?"🍔":f.category.equals("Drinks")?"🥤":"🍛")
            .append("</div><h3>").append(esc(f.name)).append("</h3><p>").append(esc(f.description)).append("</p><div class='bottom'><span class='price'>").append(money(f.price))
            .append("</span><form method='post' action='/add?id=").append(f.id).append("'><button>Add to Cart</button></form></div></article>");
        b.append("</div></main>"); return layout("Home",b.toString(),cart.size());
    }
    static String cartPage(Map<Integer,Integer> cart) {
        StringBuilder b=new StringBuilder("<main><h1>My Cart</h1>");
        if(cart.isEmpty()) b.append("<section class='panel empty'><p>Your cart is empty.</p><a class='btn' href='/'>Browse Food</a></section>");
        else {
            b.append("<section class='panel'><table><tr><th>Food</th><th>Price</th><th>Quantity</th><th>Subtotal</th><th></th></tr>");
            for(var e:cart.entrySet()){Food f=findFood(e.getKey());if(f==null)continue;
                b.append("<tr><td>").append(esc(f.name)).append("</td><td>").append(money(f.price)).append("</td><td><form class='inline' method='post' action='/update?id=").append(f.id)
                 .append("'><input type='number' name='qty' min='0' max='99' value='").append(e.getValue()).append("'><button class='small'>Update</button></form></td><td>")
                 .append(money(f.price*e.getValue())).append("</td><td><form method='post' action='/remove?id=").append(f.id).append("'><button class='danger small'>Remove</button></form></td></tr>");
            }
            b.append("</table><h2 class='total'>Total: ").append(money(total(cart))).append("</h2><a class='btn' href='/checkout'>Proceed to Checkout</a></section>");
        }
        b.append("</main>");return layout("My Cart",b.toString(),cart.size());
    }
    static String checkoutPage(Map<Integer,Integer> cart,String error) {
        String body="<main><h1>Delivery Details</h1><p class='muted'>Total amount: <b>"+money(total(cart))+"</b></p><section class='panel'><p class='error'>"+esc(error)+"</p><form class='form' method='post' action='/place'><label>Full Name</label><input name='name' required placeholder='Enter your name'><label>Phone Number</label><input name='phone' required pattern='[0-9]{10}' maxlength='10' placeholder='10-digit phone number'><label>Delivery Address</label><textarea name='address' required rows='4' placeholder='Enter your full delivery address'></textarea><button class='wide'>Place Order</button></form></section></main>";
        return layout("Checkout",body,cart.size());
    }
    static String successPage(Order o) {
        String body="<main><section class='panel success'><div class='big'>✅</div><h1>Order placed successfully!</h1><p>Your order number is <b>"+o.id+"</b>.</p><p>Order total: <b>"+money(o.total)+"</b></p><p>Thank you for ordering with Foodie.</p><a class='btn' href='/'>Order More Food</a></section></main>";
        return layout("Order Placed",body,0);
    }
    static String ordersPage() {
        StringBuilder b=new StringBuilder("<main><h1>Recent Orders</h1><section class='panel'>");
        if(ORDERS.isEmpty()) b.append("<p>No orders have been placed yet.</p>");
        else { b.append("<table><tr><th>Order ID</th><th>Customer</th><th>Items</th><th>Total</th><th>Date</th></tr>");
            synchronized(ORDERS){ for(int i=ORDERS.size()-1;i>=0;i--){Order o=ORDERS.get(i);b.append("<tr><td>").append(o.id).append("</td><td>").append(esc(o.name)).append("</td><td>").append(esc(o.items)).append("</td><td>").append(money(o.total)).append("</td><td>").append(esc(o.date)).append("</td></tr>");}}
            b.append("</table>");
        }
        b.append("</section></main>");return layout("Orders",b.toString(),0);
    }
}
