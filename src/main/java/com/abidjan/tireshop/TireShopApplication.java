package com.abidjan.tireshop;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@SpringBootApplication
public class TireShopApplication {
 public static void main(String[] args){SpringApplication.run(TireShopApplication.class,args);}
}

@Controller
@Validated
class ShopController {
 private final JdbcTemplate db;
 ShopController(JdbcTemplate db){this.db=db;}
 private static final RowMapper<Map<String,Object>> MAP=(rs,n)->{Map<String,Object> m=new LinkedHashMap<>();var md=rs.getMetaData();for(int i=1;i<=md.getColumnCount();i++)m.put(md.getColumnLabel(i).toLowerCase(),rs.getObject(i));return m;};
 @GetMapping("/") String dashboard(Model m){
  m.addAttribute("page","dashboard");
  m.addAttribute("productCount",db.queryForObject("select count(*) from products where active=true",Integer.class));
  m.addAttribute("lowStock",db.queryForList("select * from products where active=true and quantity<=reorder_level order by quantity"));
  m.addAttribute("todaySales",db.queryForObject("select coalesce(sum(total),0) from sales where cast(sold_at as date)=current_date",BigDecimal.class));
  m.addAttribute("todayCount",db.queryForObject("select count(*) from sales where cast(sold_at as date)=current_date",Integer.class));
  m.addAttribute("recentSales",db.queryForList("select s.*,c.name customer_name from sales s left join customers c on c.id=s.customer_id order by s.id desc limit 8"));
  return "dashboard";
 }
 @GetMapping("/products") String products(Model m){m.addAttribute("page","products");m.addAttribute("products",db.queryForList("select * from products where active=true order by name"));return "products";}
 @PostMapping("/products") String addProduct(@RequestParam String sku,@RequestParam String name,@RequestParam(defaultValue="") String brand,@RequestParam(defaultValue="") String tireSize,@RequestParam(defaultValue="Tire") String category,@RequestParam BigDecimal costPrice,@RequestParam BigDecimal salePrice,@RequestParam int quantity,@RequestParam(defaultValue="3") int reorderLevel,RedirectAttributes ra){
  try {db.update("insert into products(sku,name,brand,tire_size,category,cost_price,sale_price,quantity,reorder_level) values(?,?,?,?,?,?,?,?,?)",sku.trim(),name.trim(),brand,tireSize,category,costPrice,salePrice,quantity,reorderLevel);ra.addFlashAttribute("success","Produit ajouté.");}
  catch(Exception e){ra.addFlashAttribute("error","Impossible d’ajouter le produit. Vérifiez que le SKU est unique et les prix valides.");}return "redirect:/products";
 }
 @PostMapping("/products/{id}/stock") String adjustStock(@PathVariable long id,@RequestParam int quantity,@RequestParam String movementType,@RequestParam(defaultValue="") String note,RedirectAttributes ra){
  if(quantity<=0){ra.addFlashAttribute("error","La quantité doit être positive.");return "redirect:/products";}
  Integer current=db.queryForObject("select quantity from products where id=?",Integer.class,id);
  if(current==null){ra.addFlashAttribute("error","Produit introuvable.");return "redirect:/products";}
  int delta="OUT".equals(movementType)?-quantity:quantity;if(current+delta<0){ra.addFlashAttribute("error","Stock insuffisant.");return "redirect:/products";}
  db.update("update products set quantity=quantity+? where id=?",delta,id);db.update("insert into stock_movements(product_id,movement_type,quantity,note) values(?,?,?,?)",id,movementType,quantity,note);ra.addFlashAttribute("success","Stock mis à jour.");return "redirect:/products";
 }
 @GetMapping("/customers") String customers(Model m){m.addAttribute("page","customers");m.addAttribute("customers",db.queryForList("select * from customers order by name"));return "customers";}
 @PostMapping("/customers") String addCustomer(@RequestParam String name,@RequestParam(defaultValue="") String phone,@RequestParam(defaultValue="") String email,@RequestParam(defaultValue="") String vehicle,@RequestParam(defaultValue="") String plate,RedirectAttributes ra){db.update("insert into customers(name,phone,email,vehicle,plate) values(?,?,?,?,?)",name,phone,email,vehicle,plate);ra.addFlashAttribute("success","Client enregistré.");return "redirect:/customers";}
 @GetMapping("/sales/new") String saleForm(Model m){m.addAttribute("page","sales");m.addAttribute("products",db.queryForList("select * from products where active=true and quantity>0 order by name"));m.addAttribute("customers",db.queryForList("select * from customers order by name"));return "sale";}
 @Transactional @PostMapping("/sales") String createSale(@RequestParam(required=false) Long customerId,@RequestParam long productId,@RequestParam int quantity,@RequestParam(defaultValue="0") BigDecimal discount,@RequestParam String paymentMethod,@RequestParam(defaultValue="") String notes,RedirectAttributes ra){
  if(quantity<1){ra.addFlashAttribute("error","Quantité invalide.");return "redirect:/sales/new";}
  Map<String,Object> p=db.queryForMap("select * from products where id=? and active=true",productId);int stock=((Number)p.get("QUANTITY")).intValue();if(stock<quantity){ra.addFlashAttribute("error","Stock insuffisant pour ce produit.");return "redirect:/sales/new";}
  BigDecimal price=(BigDecimal)p.get("SALE_PRICE"),subtotal=price.multiply(BigDecimal.valueOf(quantity));if(discount.signum()<0||discount.compareTo(subtotal)>0){ra.addFlashAttribute("error","Remise invalide.");return "redirect:/sales/new";}BigDecimal total=subtotal.subtract(discount);
  String invoice="FAT-"+LocalDate.now().toString().replace("-","")+"-"+UUID.randomUUID().toString().substring(0,6).toUpperCase();
  db.update("insert into sales(invoice_no,customer_id,subtotal,discount,total,payment_method,notes) values(?,?,?,?,?,?,?)",invoice,customerId,subtotal,discount,total,paymentMethod,notes);
  Long saleId=db.queryForObject("select id from sales where invoice_no=?",Long.class,invoice);
  db.update("insert into sale_items(sale_id,product_id,item_name,quantity,unit_price,line_total) values(?,?,?,?,?,?)",saleId,productId,p.get("NAME"),quantity,price,total);
  db.update("update products set quantity=quantity-? where id=?",quantity,productId);db.update("insert into stock_movements(product_id,movement_type,quantity,note) values(?,?,?,?)",productId,"OUT",quantity,"Vente "+invoice);
  ra.addFlashAttribute("success","Vente enregistrée : "+invoice+" — "+total+" FCFA");return "redirect:/sales";
 }
 @GetMapping("/sales") String sales(Model m){m.addAttribute("page","sales");m.addAttribute("sales",db.queryForList("select s.*,c.name customer_name from sales s left join customers c on c.id=s.customer_id order by s.id desc limit 100"));return "sales";}
 @GetMapping("/services") String services(Model m){m.addAttribute("page","services");m.addAttribute("services",db.queryForList("select * from services order by name"));return "services";}
 @PostMapping("/services") String addService(@RequestParam String name,@RequestParam BigDecimal price,@RequestParam(defaultValue="") String description,RedirectAttributes ra){db.update("insert into services(name,price,description) values(?,?,?)",name,price,description);ra.addFlashAttribute("success","Service ajouté.");return "redirect:/services";}
 @GetMapping("/suppliers") String suppliers(Model m){m.addAttribute("page","suppliers");m.addAttribute("suppliers",db.queryForList("select * from suppliers order by name"));return "suppliers";}
 @PostMapping("/suppliers") String addSupplier(@RequestParam String name,@RequestParam(defaultValue="") String phone,@RequestParam(defaultValue="") String address,RedirectAttributes ra){db.update("insert into suppliers(name,phone,address) values(?,?,?)",name,phone,address);ra.addFlashAttribute("success","Fournisseur ajouté.");return "redirect:/suppliers";}
 @GetMapping("/expenses") String expenses(Model m){m.addAttribute("page","expenses");m.addAttribute("expenses",db.queryForList("select * from expenses order by spent_at desc,id desc"));m.addAttribute("totalExpenses",db.queryForObject("select coalesce(sum(amount),0) from expenses where month(spent_at)=month(current_date) and year(spent_at)=year(current_date)",BigDecimal.class));return "expenses";}
 @PostMapping("/expenses") String addExpense(@RequestParam String title,@RequestParam BigDecimal amount,@RequestParam(defaultValue="Divers") String category,@RequestParam(defaultValue="") String notes,RedirectAttributes ra){if(amount.signum()<=0){ra.addFlashAttribute("error","Le montant doit être positif.");return "redirect:/expenses";}db.update("insert into expenses(title,amount,category,notes) values(?,?,?,?)",title,amount,category,notes);ra.addFlashAttribute("success","Dépense enregistrée.");return "redirect:/expenses";}
 @GetMapping("/reports") String reports(Model m){m.addAttribute("page","reports");m.addAttribute("salesTotal",db.queryForObject("select coalesce(sum(total),0) from sales",BigDecimal.class));m.addAttribute("salesCount",db.queryForObject("select count(*) from sales",Integer.class));m.addAttribute("expensesTotal",db.queryForObject("select coalesce(sum(amount),0) from expenses",BigDecimal.class));m.addAttribute("grossMargin",db.queryForObject("select coalesce(sum(si.line_total-si.quantity*p.cost_price),0) from sale_items si join products p on p.id=si.product_id",BigDecimal.class));m.addAttribute("topProducts",db.queryForList("select item_name,sum(quantity) qty,sum(line_total) revenue from sale_items group by item_name order by qty desc limit 10"));return "reports";}
 @GetMapping("/invoice/{id}") String invoice(@PathVariable long id,Model m){m.addAttribute("sale",db.queryForMap("select s.*,c.name customer_name,c.phone customer_phone from sales s left join customers c on c.id=s.customer_id where s.id=?",id));m.addAttribute("items",db.queryForList("select * from sale_items where sale_id=?",id));return "invoice";}
}
