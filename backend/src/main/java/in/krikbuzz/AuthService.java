package in.krikbuzz;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService implements ApplicationRunner {
    public record User(long id, String email, String name, String role) {}
    record Account(User user,String hash) {}
    private final JdbcTemplate db;
    private final Pbkdf2PasswordEncoder passwords =
        new Pbkdf2PasswordEncoder("",16,600000,Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
    private final SecureRandom random = new SecureRandom();
    @Value("${app.admin-email:}") String adminEmail;
    @Value("${app.admin-password:}") String adminPassword;

    AuthService(JdbcTemplate db) { this.db=db; }

    @Override public void run(ApplicationArguments args) {
        if (adminEmail.isBlank() && adminPassword.isEmpty()) return;
        if (adminEmail.isBlank() || adminPassword.length()<16 || adminPassword.length()>128)
            throw new IllegalStateException("Provide a fresh admin email and a 16-128 character admin password.");
        String email = email(adminEmail);
        Account existing = account(email);
        if (existing==null) insert(email,"Match admin",adminPassword,"admin");
        else if (!existing.user.role.equals("admin"))
            throw new IllegalStateException("That address belongs to a fan. Choose a new admin email.");
    }
    String email(String input) {
        String email=Problem.text(input,254).toLowerCase(Locale.ROOT);
        if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) throw new Problem(422,"Invalid email.");
        return email;
    }
    void checkPassword(String pass) {
        if (pass==null || pass.isBlank() || pass.length()<8 || pass.length()>128)
            throw new Problem(422,"Use 8 to 128 characters for the password.");
    }
    void insert(String email,String name,String pass,String role) {
        db.update("INSERT INTO fans(email,display_name,password_hash,fan_role) VALUES(?,?,?,?)",
            email,name,passwords.encode(pass),role);
    }
    Account account(String email) {
        return db.query("SELECT * FROM fans WHERE email=?", (rs,i) -> new Account(
            new User(rs.getLong("id"),email,rs.getString("display_name"),rs.getString("fan_role")),
            rs.getString("password_hash")),email).stream().findFirst().orElse(null);
    }
    Map<String,Object> signup(String address,String name,String pass) {
        checkPassword(pass);
        String email=email(address);
        insert(email,Problem.text(name,40),pass,"fan");
        return issue(account(email).user);
    }
    Map<String,Object> login(String address,String pass) {
        checkPassword(pass);
        Account a=account(email(address));
        if (a==null || !passwords.matches(pass,a.hash)) throw new Problem(401,"Invalid email or password.");
        return issue(a.user);
    }
    String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    Map<String,Object> issue(User user) {
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long now=System.currentTimeMillis();
        db.update("DELETE FROM sessions WHERE expires<=?",now);
        db.update("INSERT INTO sessions(digest,fan_id,expires) VALUES(?,?,?)",digest(token),user.id,now+86400000L);
        return Map.of("token",token,"user",user);
    }
    User require(String header) {
        if (header!=null && header.regionMatches(true,0,"Bearer ",0,7)) {
            var rows=db.query("""
                SELECT f.id,f.email,f.display_name,f.fan_role FROM fans f JOIN sessions s ON f.id=s.fan_id
                WHERE s.digest=? AND s.expires>?
                """,(rs,i)->new User(rs.getLong(1),rs.getString(2),rs.getString(3),rs.getString(4)),
                digest(header.substring(7)),System.currentTimeMillis());
            if (!rows.isEmpty()) return rows.getFirst();
        }
        throw new Problem(401,"Sign in to continue.");
    }
    void logout(String header) {
        require(header);
        db.update("DELETE FROM sessions WHERE digest=?",digest(header.substring(7)));
    }
}
