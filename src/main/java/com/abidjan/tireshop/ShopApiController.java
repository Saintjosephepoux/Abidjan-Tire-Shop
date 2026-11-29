package com.abidjan.tireshop;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** JSON REST endpoints for connecting a separate HTML/JavaScript frontend. */
@RestController
@RequestMapping("/api")
@Validated
class ShopApiController {
    private final JdbcTemplate db;

    ShopApiController(JdbcTemplate db) { this.db = db; }

    @GetMapping("/health")
    Map<String, Object> health() { return Map.of("status", "UP", "application", "Abidjan Tire Shop"); }

    @GetMapping("/dashboard")
    Map<String, Object> dashboard() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("activeProducts", db.queryForObject("select count(*) from products where active=true", Integer.class));
        result.put("lowStockCount", db.queryForObject("select count(*) from products where active=true and quantity<=reorder_level", Integer.class));
        result.put("todaySalesXof", db.queryForObject("select coalesce(sum(total),0) from sales where cast(sold_at as date)=current_date", BigDecimal.class));
        result.put("todaySaleCount", db.queryForObject("select count(*) from sales where cast(sold_at as date)=current_date", Integer.class));
        return result;
    }

    @GetMapping("/products")
    List<Map<String, Object>> products() {
        return db.queryForList("select id,sku,name,brand,tire_size,category,cost_price,sale_price,quantity,reorder_level from products where active=true order by name");
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> addProduct(@Valid @RequestBody ProductRequest request) {
        try {
            db.update("insert into products(sku,name,brand,tire_size,category,cost_price,sale_price,quantity,reorder_level) values(?,?,?,?,?,?,?,?,?)",
                request.sku().trim(), request.name().trim(), empty(request.brand()), empty(request.tireSize()),
                request.category() == null || request.category().isBlank() ? "Tire" : request.category().trim(),
                request.costPrice(), request.salePrice(), request.quantity(), request.reorderLevel());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "SKU already exists");
        }
        return db.queryForMap("select * from products where sku=?", request.sku().trim());
    }

    @GetMapping("/customers")
    List<Map<String, Object>> customers() {
        return db.queryForList("select id,name,phone,email,vehicle,plate from customers order by name");
    }

    @PostMapping("/customers")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> addCustomer(@Valid @RequestBody CustomerRequest request) {
        db.update("insert into customers(name,phone,email,vehicle,plate) values(?,?,?,?,?)",
            request.name().trim(), empty(request.phone()), empty(request.email()), empty(request.vehicle()), empty(request.plate()));
        Long id = db.queryForObject("select max(id) from customers", Long.class);
        return db.queryForMap("select id,name,phone,email,vehicle,plate from customers where id=?", id);
    }

    @GetMapping("/sales")
    List<Map<String, Object>> sales() {
        return db.queryForList("select s.id,s.invoice_no,s.sold_at,s.subtotal,s.discount,s.total,s.payment_method,s.payment_status,c.name customer_name from sales s left join customers c on c.id=s.customer_id order by s.id desc limit 100");
    }

    @PostMapping("/sales")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Map<String, Object> createSale(@Valid @RequestBody SaleRequest request) {
        Map<String, Object> product;
        try {
            product = db.queryForMap("select * from products where id=? and active=true for update", request.productId());
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }
        int stock = ((Number) product.get("QUANTITY")).intValue();
        if (stock < request.quantity()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock");
        BigDecimal unitPrice = (BigDecimal) product.get("SALE_PRICE");
        BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(request.quantity()));
        BigDecimal discount = request.discount() == null ? BigDecimal.ZERO : request.discount();
        if (discount.signum() < 0 || discount.compareTo(subtotal) > 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Discount must be between 0 and subtotal");
        BigDecimal total = subtotal.subtract(discount);
        String invoice = "FAT-" + LocalDate.now().toString().replace("-", "") + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        db.update("insert into sales(invoice_no,customer_id,subtotal,discount,total,payment_method,notes) values(?,?,?,?,?,?,?)",
            invoice, request.customerId(), subtotal, discount, total, request.paymentMethod().trim(), empty(request.notes()));
        Long saleId = db.queryForObject("select id from sales where invoice_no=?", Long.class, invoice);
        db.update("insert into sale_items(sale_id,product_id,item_name,quantity,unit_price,line_total) values(?,?,?,?,?,?)",
            saleId, request.productId(), product.get("NAME"), request.quantity(), unitPrice, total);
        db.update("update products set quantity=quantity-? where id=?", request.quantity(), request.productId());
        db.update("insert into stock_movements(product_id,movement_type,quantity,note) values(?,?,?,?)",
            request.productId(), "OUT", request.quantity(), "Sale " + invoice);
        return Map.of("saleId", saleId, "invoiceNo", invoice, "subtotalXof", subtotal,
            "discountXof", discount, "totalXof", total, "currency", "XOF", "status", "PAID");
    }

    private static String empty(String value) { return value == null ? "" : value.trim(); }

    record ProductRequest(@NotBlank String sku, @NotBlank String name, String brand, String tireSize,
                          String category, @NotNull @PositiveOrZero BigDecimal costPrice,
                          @NotNull @PositiveOrZero BigDecimal salePrice, @PositiveOrZero int quantity,
                          @PositiveOrZero int reorderLevel) {}
    record CustomerRequest(@NotBlank String name, String phone, String email, String vehicle, String plate) {}
    record SaleRequest(@NotNull @Positive Long productId, Long customerId, @Positive int quantity,
                      BigDecimal discount, @NotBlank String paymentMethod, String notes) {}
}
