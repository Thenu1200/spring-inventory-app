package com.thenu.inventory.form;

import java.text.Normalizer;
import java.util.List;

import com.thenu.inventory.entity.Customer;
import com.thenu.inventory.validation.Katakana;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class CustomerForm {

    // The 47 prefectures in the standard order (north to south), for the dropdown
    public static final List<String> PREFECTURES = List.of(
            "北海道", "青森県", "岩手県", "宮城県", "秋田県", "山形県", "福島県",
            "茨城県", "栃木県", "群馬県", "埼玉県", "千葉県", "東京都", "神奈川県",
            "新潟県", "富山県", "石川県", "福井県", "山梨県", "長野県", "岐阜県",
            "静岡県", "愛知県", "三重県", "滋賀県", "京都府", "大阪府", "兵庫県",
            "奈良県", "和歌山県", "鳥取県", "島根県", "岡山県", "広島県", "山口県",
            "徳島県", "香川県", "愛媛県", "高知県", "福岡県", "佐賀県", "長崎県",
            "熊本県", "大分県", "宮崎県", "鹿児島県", "沖縄県");

    @NotBlank(message = "{customer.customerCode.required}")
    @Size(max = 20, message = "{customer.customerCode.size}")
    @Pattern(regexp = "^C-\\d{5}$", message = "{customer.customerCode.pattern}")
    private String customerCode;

    @NotBlank(message = "{customer.companyName.required}")
    @Size(max = 100, message = "{customer.companyName.size}")
    private String companyName;

    @NotBlank(message = "{customer.companyNameKana.required}")
    @Size(max = 200, message = "{customer.companyNameKana.size}")
    @Katakana
    private String companyNameKana;

    @NotBlank(message = "{customer.department.required}")
    @Size(max = 100, message = "{customer.department.size}")
    private String department;

    @NotBlank(message = "{customer.contactLastName.required}")
    @Size(max = 50, message = "{customer.contactName.size}")
    private String contactLastName;

    @NotBlank(message = "{customer.contactFirstName.required}")
    @Size(max = 50, message = "{customer.contactName.size}")
    private String contactFirstName;

    @NotBlank(message = "{customer.contactLastNameKana.required}")
    @Size(max = 50, message = "{customer.contactName.size}")
    @Katakana
    private String contactLastNameKana;

    @NotBlank(message = "{customer.contactFirstNameKana.required}")
    @Size(max = 50, message = "{customer.contactName.size}")
    @Katakana
    private String contactFirstNameKana;

    @NotBlank(message = "{customer.postalCode.required}")
    @Pattern(regexp = "^\\d{3}-\\d{4}$", message = "{customer.postalCode.pattern}")
    private String postalCode;

    @NotBlank(message = "{customer.prefecture.required}")
    private String prefecture;

    @NotBlank(message = "{customer.city.required}")
    @Size(max = 100, message = "{customer.city.size}")
    private String city;

    @NotBlank(message = "{customer.addressLine.required}")
    @Size(max = 200, message = "{customer.addressLine.size}")
    private String addressLine;

    @Size(max = 100, message = "{customer.building.size}")
    private String building;

    @NotBlank(message = "{customer.phone.required}")
    @Size(max = 20, message = "{customer.phone.size}")
    @Pattern(regexp = "^0\\d{1,4}-\\d{1,4}-\\d{3,4}$", message = "{customer.phone.pattern}")
    private String phone;

    @NotBlank(message = "{customer.email.required}")
    @Size(max = 255, message = "{customer.email.size}")
    @Email(message = "{customer.email.pattern}")
    private String email;

    // ---------- normalization helpers ----------

    // NFKC: full-width letters/digits → half-width, half-width katakana → full-width
    private static String normalize(String value) {
        return (value == null) ? null : Normalizer.normalize(value, Normalizer.Form.NFKC).trim();
    }

    // Turns the many dash-like characters people type into a plain hyphen.
    // Numbers-only fields also treat the long-vowel mark ー as a hyphen (a common typo when
    // typing in Japanese input mode); addresses don't, because ー appears in katakana place names.
    private static String unifyHyphens(String value) {
        return (value == null) ? null : value.replaceAll("[‐‑‒–—―−－]", "-");
    }

    private static String unifyHyphensInNumber(String value) {
        return (value == null) ? null : unifyHyphens(value).replace('ー', '-');
    }

    // ひらがな → カタカナ, so a user who types the reading in hiragana isn't rejected
    private static String toKatakana(String value) {
        if (value == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            sb.append(c >= 'ぁ' && c <= 'ゖ' ? (char) (c + 0x60) : c);
        }
        return sb.toString();
    }

    @AssertTrue(message = "{customer.prefecture.invalid}")
    public boolean isPrefectureValid() {
        return prefecture == null || prefecture.isEmpty() || PREFECTURES.contains(prefecture);
    }

    // ---------- Getters and Setters ----------

    public String getCustomerCode() {
        return customerCode;
    }

    public void setCustomerCode(String customerCode) {
        String v = unifyHyphensInNumber(normalize(customerCode));
        this.customerCode = (v == null) ? null : v.toUpperCase();
    }

    public String getCompanyName() {
        return companyName;
    }

    public void setCompanyName(String companyName) {
        this.companyName = normalize(companyName);
    }

    public String getCompanyNameKana() {
        return companyNameKana;
    }

    public void setCompanyNameKana(String companyNameKana) {
        this.companyNameKana = toKatakana(normalize(companyNameKana));
    }

    public String getDepartment() {
        return department;
    }

    public void setDepartment(String department) {
        this.department = normalize(department);
    }

    public String getContactLastName() {
        return contactLastName;
    }

    public void setContactLastName(String contactLastName) {
        this.contactLastName = normalize(contactLastName);
    }

    public String getContactFirstName() {
        return contactFirstName;
    }

    public void setContactFirstName(String contactFirstName) {
        this.contactFirstName = normalize(contactFirstName);
    }

    public String getContactLastNameKana() {
        return contactLastNameKana;
    }

    public void setContactLastNameKana(String contactLastNameKana) {
        this.contactLastNameKana = toKatakana(normalize(contactLastNameKana));
    }

    public String getContactFirstNameKana() {
        return contactFirstNameKana;
    }

    public void setContactFirstNameKana(String contactFirstNameKana) {
        this.contactFirstNameKana = toKatakana(normalize(contactFirstNameKana));
    }

    public String getPostalCode() {
        return postalCode;
    }

    // Accepts "1234567", "123-4567" or "１２３－４５６７" and stores "123-4567"
    public void setPostalCode(String postalCode) {
        String v = unifyHyphensInNumber(normalize(postalCode));
        if (v != null && v.matches("^\\d{7}$")) {
            v = v.substring(0, 3) + "-" + v.substring(3);
        }
        this.postalCode = v;
    }

    public String getPrefecture() {
        return prefecture;
    }

    public void setPrefecture(String prefecture) {
        this.prefecture = normalize(prefecture);
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = normalize(city);
    }

    public String getAddressLine() {
        return addressLine;
    }

    // Street numbers like "１－２－３" become "1-2-3"
    public void setAddressLine(String addressLine) {
        this.addressLine = unifyHyphens(normalize(addressLine));
    }

    public String getBuilding() {
        return building;
    }

    // An empty building field is stored as NULL, not as an empty string
    public void setBuilding(String building) {
        String v = normalize(building);
        this.building = (v == null || v.isEmpty()) ? null : v;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = unifyHyphensInNumber(normalize(phone));
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = normalize(email);
    }

    public static CustomerForm from(Customer customer) {
        CustomerForm form = new CustomerForm();
        form.setCustomerCode(customer.getCustomerCode());
        form.setCompanyName(customer.getCompanyName());
        form.setCompanyNameKana(customer.getCompanyNameKana());
        form.setDepartment(customer.getDepartment());
        form.setContactLastName(customer.getContactLastName());
        form.setContactFirstName(customer.getContactFirstName());
        form.setContactLastNameKana(customer.getContactLastNameKana());
        form.setContactFirstNameKana(customer.getContactFirstNameKana());
        form.setPostalCode(customer.getPostalCode());
        form.setPrefecture(customer.getPrefecture());
        form.setCity(customer.getCity());
        form.setAddressLine(customer.getAddressLine());
        form.setBuilding(customer.getBuilding());
        form.setPhone(customer.getPhone());
        form.setEmail(customer.getEmail());
        return form;
    }
}
