"""Remove MicroPOS activation gates from an Apktool-decoded project."""

from pathlib import Path
import re
import sys


STATIC = "Lmismpos/mis/mismpos/MPOSStatic;"
HELP_LAYOUT = """<?xml version="1.0" encoding="utf-8"?>
<ScrollView android:id="@id/query_reports_main" android:layoutDirection="rtl" android:background="@color/colorback" android:fillViewport="true" android:layout_width="match_parent" android:layout_height="match_parent"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <LinearLayout android:orientation="vertical" android:paddingLeft="@dimen/activity_horizontal_margin" android:paddingTop="@dimen/activity_vertical_margin" android:paddingRight="@dimen/activity_horizontal_margin" android:paddingBottom="@dimen/activity_vertical_margin" android:layout_width="match_parent" android:layout_height="wrap_content">
        <TextView android:textSize="22.0sp" android:textStyle="bold" android:textColor="@color/colorPrimary" android:gravity="center" android:layout_width="match_parent" android:layout_height="wrap_content" android:text="المساعدة والدعم الفني" />
        <TextView android:textSize="14.0sp" android:textColor="#616161" android:gravity="center" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="6.0dp" android:layout_marginBottom="16.0dp" android:text="اضغط على الرقم للاتصال المباشر أو اختر واتساب للمحادثة" />
        <TextView android:textSize="18.0sp" android:textStyle="bold" android:textColor="@android:color/black" android:gravity="center" android:id="@id/buth8" android:background="@drawable/my_custom_line" android:paddingRight="5.0dp" android:layout_width="match_parent" android:layout_height="60.0dp" android:layout_marginBottom="10.0dp" android:text="قناة البرنامج على اليوتيوب" android:drawableLeft="@raw/video" />
        <TextView android:textSize="16.0sp" android:textStyle="bold" android:textColor="@color/colorPrimary" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="12.0dp" android:text="أرقام الدعم الفني" />
        <LinearLayout android:orientation="vertical" android:background="@drawable/support_card" android:padding="14.0dp" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="10.0dp">
            <TextView android:textSize="20.0sp" android:textStyle="bold" android:textColor="#212121" android:gravity="center" android:layout_width="match_parent" android:layout_height="wrap_content" android:clickable="true" android:focusable="true" android:tag="01000708595" android:onClick="supportCall" android:text="01000708595" android:drawableLeft="@android:drawable/ic_menu_call" android:drawablePadding="8.0dp" />
            <LinearLayout android:orientation="horizontal" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="12.0dp">
                <TextView android:textSize="15.0sp" android:textStyle="bold" android:textColor="@android:color/white" android:gravity="center" android:paddingTop="10.0dp" android:paddingBottom="10.0dp" android:layout_width="0.0dp" android:layout_height="wrap_content" android:layout_weight="1.0" android:layout_marginEnd="5.0dp" android:background="@drawable/support_btn_call" android:clickable="true" android:focusable="true" android:tag="01000708595" android:onClick="supportCall" android:text="اتصال" />
                <TextView android:textSize="15.0sp" android:textStyle="bold" android:textColor="@android:color/white" android:gravity="center" android:paddingTop="10.0dp" android:paddingBottom="10.0dp" android:layout_width="0.0dp" android:layout_height="wrap_content" android:layout_weight="1.0" android:layout_marginStart="5.0dp" android:background="@drawable/support_btn_whatsapp" android:clickable="true" android:focusable="true" android:tag="201000708595" android:onClick="supportWhatsApp" android:text="واتساب" />
            </LinearLayout>
        </LinearLayout>
        <LinearLayout android:orientation="vertical" android:background="@drawable/support_card" android:padding="14.0dp" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="10.0dp" android:layout_marginBottom="10.0dp">
            <TextView android:textSize="20.0sp" android:textStyle="bold" android:textColor="#212121" android:gravity="center" android:layout_width="match_parent" android:layout_height="wrap_content" android:clickable="true" android:focusable="true" android:tag="01550222550" android:onClick="supportCall" android:text="01550222550" android:drawableLeft="@android:drawable/ic_menu_call" android:drawablePadding="8.0dp" />
            <LinearLayout android:orientation="horizontal" android:layout_width="match_parent" android:layout_height="wrap_content" android:layout_marginTop="12.0dp">
                <TextView android:textSize="15.0sp" android:textStyle="bold" android:textColor="@android:color/white" android:gravity="center" android:paddingTop="10.0dp" android:paddingBottom="10.0dp" android:layout_width="0.0dp" android:layout_height="wrap_content" android:layout_weight="1.0" android:layout_marginEnd="5.0dp" android:background="@drawable/support_btn_call" android:clickable="true" android:focusable="true" android:tag="01550222550" android:onClick="supportCall" android:text="اتصال" />
                <TextView android:textSize="15.0sp" android:textStyle="bold" android:textColor="@android:color/white" android:gravity="center" android:paddingTop="10.0dp" android:paddingBottom="10.0dp" android:layout_width="0.0dp" android:layout_height="wrap_content" android:layout_weight="1.0" android:layout_marginStart="5.0dp" android:background="@drawable/support_btn_whatsapp" android:clickable="true" android:focusable="true" android:tag="201550222550" android:onClick="supportWhatsApp" android:text="واتساب" />
            </LinearLayout>
        </LinearLayout>
    </LinearLayout>
</ScrollView>
"""

DISCOUNT_MODE_SMALI = """.class public Lmismpos/mis/mismpos/DiscountMode;
.super Ljava/lang/Object;
.source "SourceFile"


# direct methods
.method public static bind(Landroid/view/View;IIII)V
    .locals 11

    invoke-virtual {p0, p1}, Landroid/view/View;->findViewById(I)Landroid/view/View;

    move-result-object v3

    check-cast v3, Landroid/widget/RadioGroup;

    const v8, 0x7f09064a

    invoke-virtual {p0, v8}, Landroid/view/View;->findViewById(I)Landroid/view/View;

    move-result-object v4

    check-cast v4, Landroid/widget/TextView;

    invoke-virtual {p0, p2}, Landroid/view/View;->findViewById(I)Landroid/view/View;

    move-result-object v5

    check-cast v5, Landroid/widget/TextView;

    invoke-virtual {p0, p3}, Landroid/view/View;->findViewById(I)Landroid/view/View;

    move-result-object v6

    check-cast v6, Landroid/widget/TextView;

    new-instance v7, Lmismpos/mis/mismpos/DiscountMode$1;

    invoke-direct {v7, v4, v5, v6, p4}, Lmismpos/mis/mismpos/DiscountMode$1;-><init>(Landroid/widget/TextView;Landroid/widget/TextView;Landroid/widget/TextView;I)V

    invoke-virtual {v3, v7}, Landroid/widget/RadioGroup;->setOnCheckedChangeListener(Landroid/widget/RadioGroup$OnCheckedChangeListener;)V

    invoke-virtual {v4}, Landroid/widget/TextView;->isEnabled()Z

    move-result v7

    invoke-virtual {v5}, Landroid/widget/TextView;->isEnabled()Z

    move-result v8

    and-int/2addr v7, v8

    invoke-virtual {v3, v7}, Landroid/widget/RadioGroup;->setEnabled(Z)V

    const/4 v9, 0x0

    :cond_loop
    invoke-virtual {v3}, Landroid/widget/RadioGroup;->getChildCount()I

    move-result v10

    if-ge v9, v10, :cond_done

    invoke-virtual {v3, v9}, Landroid/view/ViewGroup;->getChildAt(I)Landroid/view/View;

    move-result-object v10

    invoke-virtual {v10, v7}, Landroid/view/View;->setEnabled(Z)V

    add-int/lit8 v9, v9, 0x1

    goto :cond_loop

    :cond_done
    return-void
.end method

.method public static bindItem(Landroid/view/View;)V
    .locals 4

    const v0, 0x7f090736

    const v1, 0x7f090649

    const v2, 0x7f0906ab

    const v3, 0x7f09073a

    invoke-static {p0, v0, v1, v2, v3}, Lmismpos/mis/mismpos/DiscountMode;->bind(Landroid/view/View;IIII)V

    return-void
.end method

.method public static bindSale(Landroid/view/View;)V
    .locals 4

    const v0, 0x7f090737

    const v1, 0x7f090649

    const v2, 0x7f09070c

    const v3, 0x7f09073c

    invoke-static {p0, v0, v1, v2, v3}, Lmismpos/mis/mismpos/DiscountMode;->bind(Landroid/view/View;IIII)V

    return-void
.end method

.method public static bindPurchase(Landroid/view/View;)V
    .locals 4

    const v0, 0x7f090738

    const v1, 0x7f0906a1

    const v2, 0x7f09070c

    const v3, 0x7f09073e

    invoke-static {p0, v0, v1, v2, v3}, Lmismpos/mis/mismpos/DiscountMode;->bind(Landroid/view/View;IIII)V

    return-void
.end method

.method public static disableSale(Landroid/view/View;)V
    .locals 1

    const v0, 0x7f090737

    invoke-static {p0, v0}, Lmismpos/mis/mismpos/DiscountMode;->disable(Landroid/view/View;I)V

    return-void
.end method

.method public static disablePurchase(Landroid/view/View;)V
    .locals 1

    const v0, 0x7f090738

    invoke-static {p0, v0}, Lmismpos/mis/mismpos/DiscountMode;->disable(Landroid/view/View;I)V

    return-void
.end method

.method public static disable(Landroid/view/View;I)V
    .locals 5

    invoke-virtual {p0, p1}, Landroid/view/View;->findViewById(I)Landroid/view/View;

    move-result-object v3

    check-cast v3, Landroid/widget/RadioGroup;

    const/4 v4, 0x0

    invoke-virtual {v3, v4}, Landroid/widget/RadioGroup;->setEnabled(Z)V

    const/4 v1, 0x0

    :cond_loop
    invoke-virtual {v3}, Landroid/widget/RadioGroup;->getChildCount()I

    move-result v2

    if-ge v1, v2, :cond_done

    invoke-virtual {v3, v1}, Landroid/view/ViewGroup;->getChildAt(I)Landroid/view/View;

    move-result-object v2

    invoke-virtual {v2, v4}, Landroid/view/View;->setEnabled(Z)V

    add-int/lit8 v1, v1, 0x1

    goto :cond_loop

    :cond_done
    return-void
.end method

.method public static format(D)Ljava/lang/String;
    .locals 2

    invoke-static {p0, p1}, Ljava/math/BigDecimal;->valueOf(D)Ljava/math/BigDecimal;

    move-result-object v0

    const/4 v1, 0x4

    invoke-virtual {v0, v1, v1}, Ljava/math/BigDecimal;->setScale(II)Ljava/math/BigDecimal;

    move-result-object v0

    invoke-virtual {v0}, Ljava/math/BigDecimal;->toString()Ljava/lang/String;

    move-result-object v0

    return-object v0
.end method
"""

DISCOUNT_LISTENER_SMALI = """.class public Lmismpos/mis/mismpos/DiscountMode$1;
.super Ljava/lang/Object;
.source "SourceFile"

# interfaces
.implements Landroid/widget/RadioGroup$OnCheckedChangeListener;


# instance fields
.field private final a:Landroid/widget/TextView;

.field private final b:Landroid/widget/TextView;

.field private final c:Landroid/widget/TextView;

.field private final d:I


# direct methods
.method public constructor <init>(Landroid/widget/TextView;Landroid/widget/TextView;Landroid/widget/TextView;I)V
    .locals 0

    iput-object p1, p0, Lmismpos/mis/mismpos/DiscountMode$1;->a:Landroid/widget/TextView;

    iput-object p2, p0, Lmismpos/mis/mismpos/DiscountMode$1;->b:Landroid/widget/TextView;

    iput-object p3, p0, Lmismpos/mis/mismpos/DiscountMode$1;->c:Landroid/widget/TextView;

    iput p4, p0, Lmismpos/mis/mismpos/DiscountMode$1;->d:I

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method


# virtual methods
.method public onCheckedChanged(Landroid/widget/RadioGroup;I)V
    .locals 12

    if-eqz p2, :cond_done

    :try_start_0
    iget-object v0, p0, Lmismpos/mis/mismpos/DiscountMode$1;->a:Landroid/widget/TextView;

    iget-object v1, p0, Lmismpos/mis/mismpos/DiscountMode$1;->b:Landroid/widget/TextView;

    iget-object v2, p0, Lmismpos/mis/mismpos/DiscountMode$1;->c:Landroid/widget/TextView;

    iget v3, p0, Lmismpos/mis/mismpos/DiscountMode$1;->d:I

    invoke-virtual {v2}, Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;

    move-result-object v3

    invoke-interface {v3}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;

    move-result-object v3

    invoke-static {v3}, Ljava/lang/Double;->parseDouble(Ljava/lang/String;)D

    move-result-wide v4

    iget v3, p0, Lmismpos/mis/mismpos/DiscountMode$1;->d:I

    const v6, 0x7f09073a

    if-eq v3, v6, :cond_add_discount

    const v6, 0x7f09073e

    if-ne v3, v6, :cond_base_ready

    sget-boolean v6, Lmismpos/mis/mismpos/MPOSStatic;->j2:Z

    if-nez v6, :cond_purchase_tax

    sget-boolean v6, Lmismpos/mis/mismpos/MPOSStatic;->W0:Z

    if-eqz v6, :cond_base_ready

    :cond_purchase_tax
    sget-boolean v6, Lmismpos/mis/mismpos/MPOSStatic;->V0:Z

    if-eqz v6, :cond_base_ready

    :cond_add_discount
    invoke-virtual {v1}, Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;

    move-result-object v6

    invoke-interface {v6}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;

    move-result-object v6

    invoke-static {v6}, Ljava/lang/Double;->parseDouble(Ljava/lang/String;)D

    move-result-wide v6

    add-double/2addr v4, v6

    :cond_base_ready
    iget v3, p0, Lmismpos/mis/mismpos/DiscountMode$1;->d:I

    if-ne p2, v3, :cond_value

    const/4 v3, 0x0

    invoke-virtual {v0, v3}, Landroid/widget/TextView;->setVisibility(I)V

    const/16 v3, 0x8

    invoke-virtual {v1, v3}, Landroid/widget/TextView;->setVisibility(I)V

    invoke-virtual {v0}, Landroid/widget/TextView;->requestFocus()Z

    invoke-virtual {v1}, Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;

    move-result-object v3

    invoke-interface {v3}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;

    move-result-object v3

    invoke-static {v3}, Ljava/lang/Double;->parseDouble(Ljava/lang/String;)D

    move-result-wide v6

    const-wide/16 v8, 0x0

    cmpl-double v3, v6, v8

    if-eqz v3, :cond_percent_zero

    const-wide/16 v8, 0x0

    cmpl-double v3, v4, v8

    if-lez v3, :cond_percent_zero

    const-wide/high16 v10, 0x4059000000000000L

    div-double v4, v6, v4

    mul-double v4, v4, v10

    goto :cond_percent_format

    :cond_percent_zero
    const-wide/16 v4, 0x0

    :cond_percent_format
    invoke-static {v4, v5}, Lmismpos/mis/mismpos/DiscountMode;->format(D)Ljava/lang/String;

    move-result-object v3

    invoke-virtual {v0, v3}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V

    goto :cond_done

    :cond_value
    const/16 v3, 0x8

    invoke-virtual {v0, v3}, Landroid/widget/TextView;->setVisibility(I)V

    const/4 v3, 0x0

    invoke-virtual {v1, v3}, Landroid/widget/TextView;->setVisibility(I)V

    invoke-virtual {v1}, Landroid/widget/TextView;->requestFocus()Z

    invoke-virtual {v0}, Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;

    move-result-object v3

    invoke-interface {v3}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;

    move-result-object v3

    invoke-static {v3}, Ljava/lang/Double;->parseDouble(Ljava/lang/String;)D

    move-result-wide v6

    const-wide/high16 v10, 0x4059000000000000L

    mul-double v4, v4, v6

    div-double/2addr v4, v10

    invoke-static {v4, v5}, Lmismpos/mis/mismpos/DiscountMode;->format(D)Ljava/lang/String;

    move-result-object v3

    invoke-virtual {v1, v3}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    :try_end_0
    .catch Ljava/lang/Exception; {:try_start_0 .. :try_end_0} :catch_0

    :cond_done
    return-void

    :catch_0
    nop

    return-void
.end method
"""

DISCOUNT_AMOUNT_PERCENT_WATCHER_SMALI = """.class public Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;
.super Ljava/lang/Object;
.source "SourceFile"

# interfaces
.implements Landroid/text/TextWatcher;

# instance fields
.field private final a:Landroid/widget/TextView;

.field private final b:Landroid/widget/TextView;

.field private final c:Landroid/widget/TextView;

# direct methods
.method public constructor <init>(Landroid/widget/TextView;Landroid/widget/TextView;Landroid/widget/TextView;)V
    .locals 0

    iput-object p1, p0, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;->a:Landroid/widget/TextView;

    iput-object p2, p0, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;->b:Landroid/widget/TextView;

    iput-object p3, p0, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;->c:Landroid/widget/TextView;

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

# virtual methods
.method public afterTextChanged(Landroid/text/Editable;)V
    .locals 0

    return-void
.end method

.method public beforeTextChanged(Ljava/lang/CharSequence;III)V
    .locals 0

    return-void
.end method

.method public onTextChanged(Ljava/lang/CharSequence;III)V
    .locals 6

    :try_start_0
    iget-object v0, p0, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;->b:Landroid/widget/TextView;

    invoke-virtual {v0}, Landroid/widget/TextView;->isFocused()Z

    move-result v0

    if-eqz v0, :cond_done

    iget-object v0, p0, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;->a:Landroid/widget/TextView;

    invoke-virtual {v0}, Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;

    move-result-object v0

    invoke-interface {v0}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Ljava/lang/Double;->parseDouble(Ljava/lang/String;)D

    move-result-wide v0

    iget-object v2, p0, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;->b:Landroid/widget/TextView;

    invoke-virtual {v2}, Landroid/widget/TextView;->getText()Ljava/lang/CharSequence;

    move-result-object v2

    invoke-interface {v2}, Ljava/lang/CharSequence;->toString()Ljava/lang/String;

    move-result-object v2

    invoke-static {v2}, Ljava/lang/Double;->parseDouble(Ljava/lang/String;)D

    move-result-wide v2

    const-wide/high16 v4, 0x4059000000000000L

    div-double/2addr v2, v4

    mul-double v0, v0, v2

    invoke-static {v0, v1}, Lmismpos/mis/mismpos/DiscountMode;->format(D)Ljava/lang/String;

    move-result-object v0

    iget-object v1, p0, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;->c:Landroid/widget/TextView;

    invoke-virtual {v1, v0}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    :try_end_0
    .catch Ljava/lang/Exception; {:try_start_0 .. :try_end_0} :catch_0

    :catch_0
    :cond_done
    return-void
.end method
"""


def replace_once(text, old, new, label):
    if old in text:
        if text.count(old) != 1:
            raise RuntimeError("%s: expected one match, found %d" % (label, text.count(old)))
        return text.replace(old, new, 1), 1
    if new in text:
        return text, 0
    raise RuntimeError("%s: patch target not found" % label)


def insert_after_once(text, anchor, insertion, label):
    if anchor + insertion in text:
        return text, 0
    if text.count(anchor) != 1:
        raise RuntimeError("%s: expected one anchor, found %d" % (label, text.count(anchor)))
    return text.replace(anchor, anchor + insertion, 1), 1


def no_op_method(text, signature, locals_line, label):
    anchor = signature + "\n" + locals_line + "\n"
    return insert_after_once(text, anchor, "\n    return-void\n", label)


def patch_fields(smali_dir):
    replacements = {
        "h2:Z": ("const/4", "0x1"),
        "g2:Z": ("const/4", "0x1"),
        "N:Z": ("const/4", "0x1"),
        "M:Z": ("const/4", "0x0"),
        "H:Ljava/lang/String;": ("const-string", '"R"'),
        "u:Ljava/lang/String;": ("const-string", '"forlife"'),
    }
    total = 0
    for path in smali_dir.glob("*.smali"):
        text = path.read_text(encoding="utf-8")
        changed = 0
        for field, (opcode, value) in replacements.items():
            pattern = re.compile(
                r"(?m)^(\s*)sget-(?:boolean|object)\s+([vp]\d+),\s+"
                + re.escape(STATIC + "->" + field) + r"\s*$"
            )
            text, count = pattern.subn(
                lambda m: "%s%s %s, %s" % (m.group(1), opcode, m.group(2), value),
                text,
            )
            changed += count
        if changed:
            path.write_text(text, encoding="utf-8")
            total += changed
    return total


def discount_selector(group_id, indent):
    return (
        '%s<RadioGroup android:layoutDirection="rtl" android:gravity="right|center" '
        'android:orientation="horizontal" android:id="@id/%s" '
        'android:layout_width="match_parent" android:layout_height="wrap_content">\n'
        '%s    <RadioButton android:id="@id/%s_value" android:textStyle="bold" '
        'android:textColor="@color/black" android:layout_width="wrap_content" '
        'android:layout_height="wrap_content" android:checked="true" android:button="@null" '
        'android:drawableRight="@android:drawable/btn_radio" '
        'android:text="@string/discount_mode_value" />\n'
        '%s    <RadioButton android:id="@id/%s_percent" android:textStyle="bold" '
        'android:textColor="@color/black" android:layout_width="wrap_content" '
        'android:layout_height="wrap_content" android:button="@null" '
        'android:drawableRight="@android:drawable/btn_radio" '
        'android:text="@string/discount_mode_percent" />\n'
        '%s</RadioGroup>\n'
    ) % (indent, group_id, indent, group_id, indent, group_id, indent)


def add_xml_attribute_once(text, view_id, attribute, label):
    old = 'android:id="@id/%s"' % view_id
    new = attribute + " " + old
    duplicate = attribute + " " + attribute + " " + old
    if duplicate in text:
        text = text.replace(duplicate, new)
    if new in text:
        return text, 0
    if text.count(old) != 1:
        raise RuntimeError("%s: expected one view ID, found %d" % (label, text.count(old)))
    return text.replace(old, new, 1), 1


def remove_xml_attribute_once(text, view_id, attribute, label):
    pattern = re.compile(r'<EditText\b[^>]*android:id="@id/%s"[^>]*/>' % view_id)
    matches = list(pattern.finditer(text))
    if len(matches) != 1:
        raise RuntimeError("%s: expected one view ID, found %d" % (label, len(matches)))
    match = matches[0]
    tag = match.group(0)
    replacement = re.sub(r'\s+%s="[^"]*"' % re.escape(attribute), "", tag, count=1)
    if replacement == tag:
        return text, 0
    return text[:match.start()] + replacement + text[match.end():], 1


def set_xml_attribute_once(text, view_id, attribute, value, label):
    pattern = re.compile(r'<EditText\b[^>]*android:id="@id/%s"[^>]*/>' % view_id)
    matches = list(pattern.finditer(text))
    if len(matches) != 1:
        raise RuntimeError("%s: expected one view ID, found %d" % (label, len(matches)))
    match = matches[0]
    tag = match.group(0)
    attr_pattern = r'%s="[^"]*"' % re.escape(attribute)
    desired = '%s="%s"' % (attribute, value)
    if re.search(attr_pattern, tag):
        replacement = re.sub(attr_pattern, desired, tag, count=1)
    else:
        replacement = tag.replace("/>", desired + " />", 1)
    if replacement == tag:
        return text, 0
    return text[:match.start()] + replacement + text[match.end():], 1


def patch_selector_child_ids(text, group_id, label):
    marker = 'android:id="@id/%s"' % group_id
    if text.count(marker) != 1:
        raise RuntimeError("%s: expected one selector ID, found %d" % (
            label, text.count(marker)))
    marker_position = text.find(marker)
    group_start = text.rfind("<RadioGroup", 0, marker_position)
    group_end = text.find("</RadioGroup>", marker_position)
    if group_start < 0 or group_end < 0:
        raise RuntimeError("%s: selector block not found" % label)
    group_end += len("</RadioGroup>")
    block = text[group_start:group_end]
    buttons = list(re.finditer(r"<RadioButton\b[^>]*/>", block))
    if len(buttons) != 2:
        raise RuntimeError("%s: expected two radio buttons, found %d" % (
            label, len(buttons)))
    changed = 0
    for button, mode in zip(reversed(buttons), ("percent", "value")):
        tag = button.group(0)
        desired_id = "%s_%s" % (group_id, mode)
        if 'android:id="@id/%s"' % desired_id in tag:
            continue
        if "android:id=" in tag:
            raise RuntimeError("%s: unexpected radio button ID" % label)
        replacement = tag.replace(
            "<RadioButton ", '<RadioButton android:id="@id/%s" ' % desired_id, 1)
        block = block[:button.start()] + replacement + block[button.end():]
        changed += 1
    if not changed:
        return text, 0
    return text[:group_start] + block + text[group_end:], 1


def patch_item_discount_field(text, view_id, label):
    pattern = re.compile(r'<EditText\b[^>]*android:id="@id/%s"[^>]*/>' % view_id)
    matches = list(pattern.finditer(text))
    if len(matches) != 1:
        raise RuntimeError("%s: expected one discount field, found %d" % (
            label, len(matches)))
    match = matches[0]
    tag = match.group(0)
    replacement = tag
    if 'android:layout_width="match_parent"' not in replacement:
        replacement, width_changes = re.subn(
            r'android:layout_width="[^"]*"',
            'android:layout_width="match_parent"',
            replacement,
            count=1,
        )
        if width_changes != 1:
            raise RuntimeError("%s: width not found" % label)
    replacement = re.sub(r'\s+android:layout_weight="[^"]*"', "", replacement, count=1)
    if replacement == tag:
        return text, 0
    return text[:match.start()] + replacement + text[match.end():], 1


def insert_selector_before_view(text, view_id, group_id, label):
    if '@id/%s"' % group_id in text:
        return text, 0
    anchor = 'android:id="@id/%s"' % view_id
    position = text.find(anchor)
    if position < 0:
        raise RuntimeError("%s: view not found" % label)
    line_start = text.rfind("\n", 0, position) + 1
    row_start = text.rfind("<LinearLayout", 0, line_start)
    if row_start < 0:
        raise RuntimeError("%s: row not found" % label)
    insertion = discount_selector(group_id, "            ")
    return text[:line_start] + insertion + text[line_start:], 1


def patch_discount_strings(root):
    path = root / "res" / "values" / "strings.xml"
    text = path.read_text(encoding="utf-8")
    additions = {
        "discount_mode_value": "قيمة",
        "discount_mode_percent": "نسبة",
    }
    if text.count("</resources>") != 1:
        raise RuntimeError("discount strings: resources closing tag not found")
    added = 0
    for name, value in additions.items():
        if 'name="%s"' % name not in text:
            marker = "    <string name=\"%s\">%s</string>\n" % (name, value)
            text = text.replace("</resources>", marker + "</resources>", 1)
            added += 1
    path.write_text(text, encoding="utf-8")
    return added


def patch_discount_ids(root):
    path = root / "res" / "values" / "public.xml"
    text = path.read_text(encoding="utf-8")
    if text.count("</resources>") != 1:
        raise RuntimeError("discount IDs: resources closing tag not found")
    used = {
        int(value, 16)
        for value in re.findall(r'<public type="id" name="[^"]+" id="(0x[0-9a-fA-F]+)"', text)
    }
    next_id = max(used) + 1
    added = 0
    names = (
        "discount_mode_item",
        "discount_mode_sale",
        "discount_mode_purchase",
        "discount_mode_item_value",
        "discount_mode_item_percent",
        "discount_mode_sale_value",
        "discount_mode_sale_percent",
        "discount_mode_purchase_value",
        "discount_mode_purchase_percent",
    )
    for name in names:
        if 'type="id" name="%s"' % name in text:
            continue
        while next_id in used:
            next_id += 1
        entry = '    <public type="id" name="%s" id="0x%08x" />\n' % (name, next_id)
        text = text.replace("</resources>", entry + "</resources>", 1)
        used.add(next_id)
        next_id += 1
        added += 1
    path.write_text(text, encoding="utf-8")
    return added


def patch_discount_layouts(root):
    total = 0

    path = root / "res" / "layout" / "activity_saledialoglayout.xml"
    text = path.read_text(encoding="utf-8")
    if '@id/discount_mode_item"' not in text:
        old = (
            '            <LinearLayout android:orientation="horizontal" '
            'android:layout_width="0.0dp" android:layout_height="match_parent" '
            'android:layout_weight="0.7">\n'
        )
        new = (
            '            <LinearLayout android:orientation="vertical" '
            'android:layout_width="0.0dp" android:layout_height="wrap_content" '
            'android:layout_weight="0.7">\n'
            + discount_selector("discount_mode_item", "                ")
        )
        text, count = replace_once(text, old, new, "item discount layout")
        total += count
    text, count = patch_selector_child_ids(text, "discount_mode_item", "item selector IDs")
    total += count
    text, count = add_xml_attribute_once(
        text, "txtdiscontper", 'android:visibility="gone"', "item percentage visibility"
    )
    total += count
    text, count = remove_xml_attribute_once(
        text, "txtdiscontper", "android:maxLength", "item percentage length"
    )
    total += count
    for view_id in ("txtdiscont", "txtdiscontper"):
        text, count = patch_item_discount_field(
            text, view_id, "item %s width" % view_id)
        total += count
    path.write_text(text, encoding="utf-8")

    path = root / "res" / "layout" / "paylayout.xml"
    text = path.read_text(encoding="utf-8")
    text, count = insert_selector_before_view(
        text, "txtreturn", "discount_mode_sale", "sales discount layout"
    )
    total += count
    text, count = patch_selector_child_ids(text, "discount_mode_sale", "sales selector IDs")
    total += count
    text, count = add_xml_attribute_once(
        text, "txtdiscontper", 'android:visibility="gone"', "sales percentage visibility"
    )
    total += count
    text, count = remove_xml_attribute_once(
        text, "txtdiscontper", "android:maxLength", "sales percentage length"
    )
    total += count
    text, count = set_xml_attribute_once(
        text, "txtdiscontper", "android:layout_weight", "0.2", "sales percentage width"
    )
    total += count
    path.write_text(text, encoding="utf-8")

    path = root / "res" / "layout" / "purchaseslayout.xml"
    text = path.read_text(encoding="utf-8")
    text, count = insert_selector_before_view(
        text, "txtptax", "discount_mode_purchase", "purchase discount layout"
    )
    total += count
    text, count = patch_selector_child_ids(text, "discount_mode_purchase", "purchase selector IDs")
    total += count
    text, count = add_xml_attribute_once(
        text, "txtdiscontper", 'android:visibility="gone"', "purchase percentage visibility"
    )
    total += count
    text, count = remove_xml_attribute_once(
        text, "txtdiscontper", "android:maxLength", "purchase percentage length"
    )
    total += count
    text, count = set_xml_attribute_once(
        text, "txtdiscontper", "android:layout_weight", "0.2", "purchase percentage width"
    )
    total += count
    path.write_text(text, encoding="utf-8")

    return total


def patch_sale_discount_watchers(smali_dir):
    path = smali_dir / "SaleList$q0.smali"
    text = path.read_text(encoding="utf-8")
    reset_paid = (
        "    .line 36\n"
        "    iget-object v3, v0, Lmismpos/mis/mismpos/SaleList$q0;->e:Landroid/widget/EditText;\n\n"
        "    invoke-virtual {v3, v4}, Landroid/widget/EditText;->setText(Ljava/lang/CharSequence;)V\n"
    )
    if reset_paid in text:
        text = text.replace(reset_paid, "", 1)
        path.write_text(text, encoding="utf-8")
        return 1
    return 0


def patch_purchase_discount_watchers(smali_dir):
    path = smali_dir / "PurchasesList$d0.smali"
    text = path.read_text(encoding="utf-8")
    reset_paid = (
        "    .line 37\n"
        "    iget-object v3, v0, Lmismpos/mis/mismpos/PurchasesList$d0;->f:Landroid/widget/EditText;\n\n"
        "    invoke-virtual {v3, v4}, Landroid/widget/EditText;->setText(Ljava/lang/CharSequence;)V\n"
    )
    if reset_paid in text:
        text = text.replace(reset_paid, "", 1)
        path.write_text(text, encoding="utf-8")
        return 1
    return 0


def patch_discount_bindings(smali_dir):
    helper = smali_dir / "DiscountMode.smali"
    helper.write_text(DISCOUNT_MODE_SMALI, encoding="utf-8")
    listener = smali_dir / "DiscountMode$1.smali"
    listener.write_text(DISCOUNT_LISTENER_SMALI, encoding="utf-8")
    (smali_dir / "DiscountAmountPercentWatcher.smali").write_text(
        DISCOUNT_AMOUNT_PERCENT_WATCHER_SMALI, encoding="utf-8"
    )

    old_bind = re.compile(
        r'(?m)^    const-string v\d+, "discount_mode_(?:item|sale|purchase)"\n'
        r'(?:    const-string v\d+, "txt(?:discont|pdiscont|price|total)"\n){2,3}'
        r'(?:    move-object/from16 v\d+, v25\n)?'
        r'    invoke-static \{[^}]+\}, Lmismpos/mis/mismpos/DiscountMode;->bind\('
        r'Landroid/view/View;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;\)V\n'
    )
    old_disable = re.compile(
        r'(?m)^(?:    move-object/from16 v1, v25\n\n)?'
        r'    const-string v\d+, "discount_mode_(?:item|sale|purchase)"\n\n'
        r'    invoke-static \{[^}]+\}, Lmismpos/mis/mismpos/DiscountMode;->disable\('
        r'Landroid/view/View;Ljava/lang/String;\)V\n'
    )
    direct_bind = re.compile(
        r'(?m)^    const v\d+, 0x7f09073[6-8]\n'
        r'    const v\d+, 0x7f0906(?:49|a1)\n'
        r'    const v\d+, 0x7f090(?:6ab|70c)\n'
        r'    invoke-static \{[^}]+\}, Lmismpos/mis/mismpos/DiscountMode;->bind\('
        r'Landroid/view/View;III\)V\n'
    )
    direct_disable = re.compile(
        r'(?m)^(?:    move-object/from16 v1, v25\n\n)?'
        r'    const v\d+, 0x7f09073[78]\n\n'
        r'    invoke-static \{[^}]+\}, Lmismpos/mis/mismpos/DiscountMode;->disable\('
        r'Landroid/view/View;I\)V\n'
    )

    bindings = {
        "SaleListAdapter$a.smali": (
            "    invoke-virtual {v1, v2, v3}, Landroid/view/LayoutInflater;->inflate(ILandroid/view/ViewGroup;)Landroid/view/View;\n\n"
            "    move-result-object v13\n",
            "    invoke-static {v13}, Lmismpos/mis/mismpos/DiscountMode;->bindItem("
            "Landroid/view/View;)V\n",
        ),
        "SaleList.smali": (
            "    invoke-virtual {v0, v1, v14}, Landroid/view/LayoutInflater;->inflate(ILandroid/view/ViewGroup;)Landroid/view/View;\n\n"
            "    move-result-object v15\n",
            "    invoke-static {v15}, Lmismpos/mis/mismpos/DiscountMode;->bindSale("
            "Landroid/view/View;)V\n",
        ),
        "PurchasesList.smali": (
            "    invoke-virtual {v1, v2, v10}, Landroid/view/LayoutInflater;->inflate(ILandroid/view/ViewGroup;)Landroid/view/View;\n\n"
            "    move-result-object v11\n",
            "    invoke-static {v11}, Lmismpos/mis/mismpos/DiscountMode;->bindPurchase("
            "Landroid/view/View;)V\n",
        ),
        "SaleLists2.smali": (
            "    invoke-virtual {v0, v1, v2}, Landroid/view/LayoutInflater;->inflate(ILandroid/view/ViewGroup;)Landroid/view/View;\n\n"
            "    move-result-object v0\n\n"
            "    const v1, 0x7f09070c\n",
            "    invoke-static {v0}, Lmismpos/mis/mismpos/DiscountMode;->bindSale("
            "Landroid/view/View;)V\n",
        ),
        "RetSaleListAdapter$a.smali": (
            "    invoke-virtual {v0, v1, v2}, Landroid/view/LayoutInflater;->inflate(ILandroid/view/ViewGroup;)Landroid/view/View;\n\n"
            "    move-result-object v0\n\n"
            "    const v1, 0x7f0906ab\n",
            "    invoke-static {v0}, Lmismpos/mis/mismpos/DiscountMode;->bindItem("
            "Landroid/view/View;)V\n",
        ),
    }
    total = 0
    for name, (anchor, insertion) in bindings.items():
        path = smali_dir / name
        text = path.read_text(encoding="utf-8")
        text, count = insert_after_once(text, anchor, insertion, name + " discount selector")
        text = old_bind.sub("", text)
        text = direct_bind.sub("", text)
        path.write_text(text, encoding="utf-8")
        total += count

    path = smali_dir / "SaleLists2.smali"
    text = path.read_text(encoding="utf-8")
    old_locals = (
        ".method public final E(Ljava/lang/String;Ljava/lang/String;)V\n"
        "    .locals 10\n"
    )
    new_locals = (
        ".method public final E(Ljava/lang/String;Ljava/lang/String;)V\n"
        "    .locals 11\n"
    )
    if old_locals in text:
        text = text.replace(old_locals, new_locals, 1)
    elif new_locals not in text:
        raise RuntimeError("SaleLists2 E method locals not found")
    root_anchor = (
        "    invoke-static {v0}, Lmismpos/mis/mismpos/DiscountMode;->bindSale("
        "Landroid/view/View;)V\n"
    )
    root_insertion = "\n    move-object v10, v0\n"
    text = text.replace(root_anchor + root_anchor, root_anchor)
    text, count = insert_after_once(text, root_anchor, root_insertion, "SaleLists2 dialog root")
    total += count
    old_find = "    invoke-virtual {v0, v0}, Landroid/view/View;->findViewById(I)Landroid/view/View;\n"
    new_find = "    invoke-virtual {v10, v0}, Landroid/view/View;->findViewById(I)Landroid/view/View;\n"
    if old_find in text:
        text = text.replace(old_find, new_find, 1)
    elif new_find not in text:
        raise RuntimeError("SaleLists2 percentage view lookup not found")
    anchor = "    invoke-virtual {v6, p2}, Landroid/widget/TextView;->addTextChangedListener(Landroid/text/TextWatcher;)V\n"
    insertion = (
        "\n    const v0, 0x7f09064a\n\n"
        "    invoke-virtual {v10, v0}, Landroid/view/View;->findViewById(I)Landroid/view/View;\n\n"
        "    move-result-object v0\n\n"
        "    check-cast v0, Landroid/widget/EditText;\n\n"
        "    new-instance p2, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;\n\n"
        "    invoke-direct {p2, v1, v0, v6}, Lmismpos/mis/mismpos/DiscountAmountPercentWatcher;"
        "-><init>(Landroid/widget/TextView;Landroid/widget/TextView;Landroid/widget/TextView;)V\n\n"
        "    invoke-virtual {v0, p2}, Landroid/widget/EditText;"
        "->addTextChangedListener(Landroid/text/TextWatcher;)V\n"
    )
    text, count = insert_after_once(text, anchor, insertion, "SaleLists2 percentage watcher")
    path.write_text(text, encoding="utf-8")
    total += count

    disables = {
        "SaleList.smali": (
            "    .line 31\n"
            "    invoke-virtual {v0, v2}, Landroid/widget/EditText;->setEnabled(Z)V\n\n"
            "    .line 32\n"
            "    invoke-virtual {v14, v2}, Landroid/widget/EditText;->setEnabled(Z)V\n",
            "    invoke-static {v15}, Lmismpos/mis/mismpos/DiscountMode;->disableSale("
            "Landroid/view/View;)V\n",
        ),
        "PurchasesList.smali": (
            "    .line 28\n"
            "    invoke-virtual {v7, v1}, Landroid/widget/TextView;->setEnabled(Z)V\n\n"
            "    .line 29\n"
            "    invoke-virtual {v5, v1}, Landroid/widget/TextView;->setEnabled(Z)V\n",
            "    move-object/from16 v1, v25\n\n"
            "    invoke-static {v1}, Lmismpos/mis/mismpos/DiscountMode;->disablePurchase("
            "Landroid/view/View;)V\n",
        ),
    }
    for name, (anchor, insertion) in disables.items():
        path = smali_dir / name
        text = path.read_text(encoding="utf-8")
        text, count = insert_after_once(text, anchor, insertion, name + " discount permission")
        text = old_disable.sub("", text)
        text = direct_disable.sub("", text)
        path.write_text(text, encoding="utf-8")
        total += count
    return total


def patch_navigation_menu(root):
    path = root / "res" / "menu" / "activity_mposmain_drawer.xml"
    text = path.read_text(encoding="utf-8")
    removed_ids = ("nav_6", "nav_8", "nav_9", "nav_10", "nav_12", "nav_wk")
    pattern = re.compile(
        r'(?m)^[ \t]*<item\b[^>]*android:id="@id/(?:' + "|".join(removed_ids) + r')"[^>]*/>\r?\n'
    )
    text, removed = pattern.subn("", text)
    for item_id in removed_ids:
        if '@id/%s"' % item_id in text:
            raise RuntimeError("navigation item still present: %s" % item_id)
    path.write_text(text, encoding="utf-8")
    return removed


def patch_help_layout(root):
    path = root / "res" / "layout" / "help_mpos.xml"
    text = path.read_text(encoding="utf-8")
    if text == HELP_LAYOUT:
        return 0
    if text.count('android:id="@id/buth8"') != 1:
        raise RuntimeError("help layout: YouTube button not found")
    path.write_text(HELP_LAYOUT, encoding="utf-8")
    return 1


def remove_privacy_urls(smali_dir):
    total = 0
    for name in ("MPOSMainActivity.smali", "MPOSREG$s.smali", "MPOSREGUP$m.smali"):
        path = smali_dir / name
        text = path.read_text(encoding="utf-8")
        count = text.count('"https://microposmpos.com/privacy.html"')
        if count:
            text = text.replace('"https://microposmpos.com/privacy.html"', '""')
            path.write_text(text, encoding="utf-8")
        total += count
    return total


def disable_share_branch(text):
    start_marker = "    :cond_a\n    const v0, 0x7f09037a\n"
    end_marker = "    :cond_b\n"
    start = text.find(start_marker)
    if start < 0:
        if "android.intent.action.SEND" in text:
            raise RuntimeError("share branch anchor not found")
        return text, 0
    end = text.find(end_marker, start + len(start_marker))
    if end < 0:
        raise RuntimeError("share branch end not found")
    if "android.intent.action.SEND" not in text[start:end]:
        return text, 0
    replacement = (
        start_marker
        + "\n    if-ne p1, v0, :cond_b\n\n"
        + "    goto/16 :goto_0\n\n"
    )
    return text[:start] + replacement + text[end:], 1



def patch_camera_permission(smali_dir):
    """Ask for the camera permission before the scanner opens the camera."""
    path = smali_dir / "CaptureActivity.smali"
    text = path.read_text(encoding="utf-8")
    if ":cond_camperm" in text:
        return 0
    anchor = (
        ".method public onResume()V\n"
        "    .locals 8\n\n"
        "    .line 1\n"
        "    invoke-super {p0}, Landroid/app/Activity;->onResume()V\n"
    )
    insertion = (
        "\n    const-string v0, \"android.permission.CAMERA\"\n\n"
        "    invoke-static {p0, v0}, Landroidx/core/content/ContextCompat;->checkSelfPermission("
        "Landroid/content/Context;Ljava/lang/String;)I\n\n"
        "    move-result v1\n\n"
        "    if-eqz v1, :cond_camperm\n\n"
        "    filled-new-array {v0}, [Ljava/lang/String;\n\n"
        "    move-result-object v0\n\n"
        "    const/4 v1, 0x0\n\n"
        "    invoke-static {p0, v0, v1}, Landroidx/core/app/ActivityCompat;->requestPermissions("
        "Landroid/app/Activity;[Ljava/lang/String;I)V\n\n"
        "    return-void\n\n"
        "    :cond_camperm\n"
    )
    text, count = insert_after_once(text, anchor, insertion, "CaptureActivity camera permission")
    path.write_text(text, encoding="utf-8")
    return count

SUPPORT_ASSETS = {
    "support_card.xml": """<?xml version="1.0" encoding="utf-8"?>
<shape android:shape="rectangle"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <solid android:color="#ffffff" />
    <corners android:radius="14.0dp" />
    <stroke android:width="1.0dp" android:color="#e0e0e0" />
</shape>
""",
    "support_btn_call.xml": """<?xml version="1.0" encoding="utf-8"?>
<selector
  xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_pressed="true">
        <shape android:shape="rectangle">
            <solid android:color="#303f9f" />
            <corners android:radius="10.0dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="#3f51b5" />
            <corners android:radius="10.0dp" />
        </shape>
    </item>
</selector>
""",
    "support_btn_whatsapp.xml": """<?xml version="1.0" encoding="utf-8"?>
<selector
  xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_pressed="true">
        <shape android:shape="rectangle">
            <solid android:color="#1da851" />
            <corners android:radius="10.0dp" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="#25d366" />
            <corners android:radius="10.0dp" />
        </shape>
    </item>
</selector>
""",
}

SUPPORT_SMALI = """.method public supportCall(Landroid/view/View;)V
    .locals 4

    invoke-virtual {p1}, Landroid/view/View;->getTag()Ljava/lang/Object;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/Object;->toString()Ljava/lang/String;

    move-result-object v0

    new-instance v1, Ljava/lang/StringBuilder;

    invoke-direct {v1}, Ljava/lang/StringBuilder;-><init>()V

    const-string v2, "tel:"

    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Landroid/net/Uri;->parse(Ljava/lang/String;)Landroid/net/Uri;

    move-result-object v0

    :try_start_0
    new-instance v1, Landroid/content/Intent;

    const-string v2, "android.intent.action.DIAL"

    invoke-direct {v1, v2, v0}, Landroid/content/Intent;-><init>(Ljava/lang/String;Landroid/net/Uri;)V

    invoke-virtual {p0, v1}, Landroid/app/Activity;->startActivity(Landroid/content/Intent;)V
    :try_end_0
    .catch Landroid/content/ActivityNotFoundException; {:try_start_0 .. :try_end_0} :catch_0

    return-void

    :catch_0
    const/4 v1, 0x0

    const-string v2, "\\u0644\\u0627 \\u064a\\u0648\\u062c\\u062f \\u062a\\u0637\\u0628\\u064a\\u0642 \\u0644\\u0644\\u0627\\u062a\\u0635\\u0627\\u0644 \\u0639\\u0644\\u0649 \\u0647\\u0630\\u0627 \\u0627\\u0644\\u062c\\u0647\\u0627\\u0632"

    invoke-static {p0, v2, v1}, Landroid/widget/Toast;->makeText(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/widget/Toast;

    move-result-object v2

    invoke-virtual {v2}, Landroid/widget/Toast;->show()V

    return-void
.end method


.method public supportWhatsApp(Landroid/view/View;)V
    .locals 4

    invoke-virtual {p1}, Landroid/view/View;->getTag()Ljava/lang/Object;

    move-result-object v0

    invoke-virtual {v0}, Ljava/lang/Object;->toString()Ljava/lang/String;

    move-result-object v0

    new-instance v1, Ljava/lang/StringBuilder;

    invoke-direct {v1}, Ljava/lang/StringBuilder;-><init>()V

    const-string v2, "https://wa.me/"

    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v0

    invoke-static {v0}, Landroid/net/Uri;->parse(Ljava/lang/String;)Landroid/net/Uri;

    move-result-object v0

    :try_start_0
    new-instance v1, Landroid/content/Intent;

    const-string v2, "android.intent.action.VIEW"

    invoke-direct {v1, v2, v0}, Landroid/content/Intent;-><init>(Ljava/lang/String;Landroid/net/Uri;)V

    invoke-virtual {p0, v1}, Landroid/app/Activity;->startActivity(Landroid/content/Intent;)V
    :try_end_0
    .catch Landroid/content/ActivityNotFoundException; {:try_start_0 .. :try_end_0} :catch_0

    return-void

    :catch_0
    const/4 v1, 0x0

    const-string v2, "\\u0644\\u0627 \\u064a\\u0648\\u062c\\u062f \\u062a\\u0637\\u0628\\u064a\\u0642 \\u0644\\u0641\\u062a\\u062d \\u0648\\u0627\\u062a\\u0633\\u0627\\u0628"

    invoke-static {p0, v2, v1}, Landroid/widget/Toast;->makeText(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/widget/Toast;

    move-result-object v2

    invoke-virtual {v2}, Landroid/widget/Toast;->show()V

    return-void
.end method


"""


def patch_help_support_assets(root):
    folder = root / "res" / "drawable"
    added = 0
    for name, content in sorted(SUPPORT_ASSETS.items()):
        path = folder / name
        if path.is_file() and path.read_text(encoding="utf-8") == content:
            continue
        folder.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        added += 1
    return added


def patch_help_support_smali(smali_dir):
    path = smali_dir / "help_mpos.smali"
    text = path.read_text(encoding="utf-8")
    has_call = ".method public supportCall(" in text
    has_chat = ".method public supportWhatsApp(" in text
    if has_call and has_chat:
        return 0
    if has_call or has_chat:
        raise RuntimeError("help support: help_mpos.smali is partially patched")
    anchor = ".method public onBackPressed()V\n"
    if text.count(anchor) != 1:
        raise RuntimeError("help support: onBackPressed anchor not found")
    path.write_text(text.replace(anchor, SUPPORT_SMALI + anchor, 1), encoding="utf-8")
    return 2


PURCHASE_SCREENS = ("propur", "propur2", "App_Activation", "Actverror", "mandact")
PURCHASE_LAYOUTS = ("activity_propur", "activity_actverror", "activity_mandact")
STUBBED_SECTIONS = ("cus2_items", "sysdef", "sysabout")
FINISH_STUB_ANCHOR = (
    "    invoke-super {p0, p1}, Landroidx/fragment/app/FragmentActivity;"
    "->onCreate(Landroid/os/Bundle;)V\n"
)
FINISH_STUB = "\n    invoke-virtual {p0}, Landroid/app/Activity;->finish()V\n\n    return-void\n"


def replace_method_body(text, signature, new_body, label):
    """Replace one whole method, from its signature line to .end method."""
    if new_body in text:
        return text, 0
    opening = signature + "\n"
    if text.count(opening) != 1:
        raise RuntimeError(
            "%s: expected one method, found %d" % (label, text.count(opening)))
    start = text.find(opening)
    end = text.find("\n.end method", start)
    if end == -1:
        raise RuntimeError("%s: method end not found" % label)
    end += len("\n.end method")
    return text[:start] + new_body + text[end:], 1


def remove_purchase_screens(root, smali_dir):
    """Delete the activation/purchase screens from smali, layouts and manifest."""
    removed = 0
    for name in PURCHASE_SCREENS:
        for path in sorted(smali_dir.glob(name + "*.smali")):
            if path.stem == name or path.stem.startswith(name + "$"):
                path.unlink()
                removed += 1

    layouts = 0
    for folder in sorted(root.glob("res/layout*")):
        if not folder.is_dir():
            continue
        for layout in PURCHASE_LAYOUTS:
            path = folder / (layout + ".xml")
            if path.exists():
                path.unlink()
                layouts += 1

    public_path = root / "res" / "values" / "public.xml"
    if public_path.exists():
        lines = public_path.read_text(encoding="utf-8").split("\n")
        kept = [
            line for line in lines
            if not ('type="layout"' in line
                    and any('name="%s"' % layout in line for layout in PURCHASE_LAYOUTS))
        ]
        if len(kept) != len(lines):
            layouts += len(lines) - len(kept)
            public_path.write_text("\n".join(kept), encoding="utf-8")

    manifest_path = root / "AndroidManifest.xml"
    entries = 0
    text = manifest_path.read_text(encoding="utf-8")
    if text:
        kept = []
        for line in text.split("\n"):
            stripped = line.strip()
            if stripped.startswith("<activity") and any(
                    'android:name="mismpos.mis.mismpos.%s"' % name in line
                    for name in PURCHASE_SCREENS):
                entries += 1
                continue
            kept.append(line)
        if entries:
            manifest_path.write_text("\n".join(kept), encoding="utf-8")
    return removed, layouts, entries


LAUNCH_SENTINEL = "# activation screen launch removed"
START_ACTIVITY = "startActivity(Landroid/content/Intent;)V"


def disable_launches(text, class_ref, label, window=1200):
    """Neutralise every startActivity() that opens an activation screen."""
    changed = 0
    search = 0
    while True:
        start = text.find(class_ref, search)
        if start == -1:
            break
        search = start + 1
        if LAUNCH_SENTINEL in text[start:start + window]:
            continue
        call = text.find(START_ACTIVITY, start)
        if call == -1 or call - start > window:
            continue
        line_start = text.rfind("\n", 0, call) + 1
        text = (text[:line_start] + "    " + LAUNCH_SENTINEL + "\n    nop\n"
                + text[call + len(START_ACTIVITY):])
        changed += 1
    if class_ref not in text:
        raise RuntimeError("%s: class reference not found" % label)
    return text, changed


def remove_early_exit(text, anchor, label, window=220):
    """Drop the return-void that ended onCreate right after the removed launch."""
    start = text.find(anchor)
    if start == -1:
        raise RuntimeError("%s: anchor not found" % label)
    end = start + window
    idx = text.find("return-void", start, end)
    if idx == -1:
        return text, 0
    line_start = text.rfind("\n", 0, idx) + 1
    line_end = text.find("\n", idx)
    if line_end == -1:
        raise RuntimeError("%s: end of line not found" % label)
    return text[:line_start] + text[line_end + 1:], 1


def reopen_sections(smali_dir):
    """Undo the early finish() that used to close the settings and list sections."""
    reopened = 0
    for name in STUBBED_SECTIONS:
        path = smali_dir / (name + ".smali")
        if not path.exists():
            continue
        text = path.read_text(encoding="utf-8")
        text, count = replace_once(
            text, FINISH_STUB_ANCHOR + FINISH_STUB, FINISH_STUB_ANCHOR,
            name + " finish stub")
        if count:
            path.write_text(text, encoding="utf-8")
            reopened += count
    return reopened


def patch_purchase_references(smali_dir):
    """Point every surviving reference away from the deleted purchase screens."""
    references = 0

    path = smali_dir / "cus2_items.smali"
    if path.exists():
        text = path.read_text(encoding="utf-8")
        body = (
            ".method public onBackPressed()V\n"
            "    .locals 0\n"
            "\n"
            "    invoke-virtual {p0}, Landroid/app/Activity;->finish()V\n"
            "\n"
            "    return-void\n"
            ".end method"
        )
        text, count = replace_method_body(
            text, ".method public onBackPressed()V", body, "item list back button")
        if count:
            path.write_text(text, encoding="utf-8")
            references += count

    path = smali_dir / "sysdef$a.smali"
    if path.exists():
        text = path.read_text(encoding="utf-8")
        body = (
            ".method public onClick(Landroid/view/View;)V\n"
            "    .locals 2\n"
            "\n"
            "    return-void\n"
            ".end method"
        )
        text, count = replace_method_body(
            text, ".method public onClick(Landroid/view/View;)V", body,
            "registration button")
        if count:
            path.write_text(text, encoding="utf-8")
            references += count

    gate = 0
    path = smali_dir / "syssetting$f.smali"
    if path.exists():
        text = path.read_text(encoding="utf-8")
        text, gate = replace_once(
            text,
            "    if-nez p1, :cond_0\n\n    .line 2\n",
            "    goto :cond_0\n\n    .line 2\n",
            "data clearing gate",
        )
        if gate:
            path.write_text(text, encoding="utf-8")

    redirects = (
        ("Lmismpos/mis/mismpos/propur;", STATIC),
        ("Lmismpos/mis/mismpos/propur2;", "Lmismpos/mis/mismpos/sysdef;"),
        ("Lmismpos/mis/mismpos/mandact;", STATIC),
        ("Lmismpos/mis/mismpos/Actverror;", STATIC),
        ("Lmismpos/mis/mismpos/App_Activation;", STATIC),
    )
    for path in smali_dir.glob("*.smali"):
        text = path.read_text(encoding="utf-8")
        changed = 0
        for old, new in redirects:
            if old in text:
                changed += text.count(old)
                text = text.replace(old, new)
        if changed:
            path.write_text(text, encoding="utf-8")
            references += changed

    return references, gate


def main():
    if len(sys.argv) != 2:
        raise SystemExit("usage: python patch_micropos.py <apktool-project>")
    root = Path(sys.argv[1]).resolve()
    smali_dir = root / "smali_classes2" / "mismpos" / "mis" / "mismpos"
    if not smali_dir.is_dir():
        raise SystemExit("smali directory not found: %s" % smali_dir)

    field_reads = patch_fields(smali_dir)
    discount_strings = patch_discount_strings(root)
    discount_ids = patch_discount_ids(root)
    discount_layouts = patch_discount_layouts(root)
    discount_bindings = patch_discount_bindings(smali_dir)
    sale_discount_watchers = patch_sale_discount_watchers(smali_dir)
    purchase_discount_watchers = patch_purchase_discount_watchers(smali_dir)
    menu_items = patch_navigation_menu(root)
    help_layouts = patch_help_layout(root)
    privacy_urls = remove_privacy_urls(smali_dir)
    camera_permission = patch_camera_permission(smali_dir)
    support_assets = patch_help_support_assets(root)
    support_methods = patch_help_support_smali(smali_dir)
    purchase_files, purchase_layouts, purchase_manifest = remove_purchase_screens(
        root, smali_dir)
    reopened_sections = reopen_sections(smali_dir)
    purchase_refs, purchase_gate = patch_purchase_references(smali_dir)

    main_path = smali_dir / "MPOSMainActivity.smali"
    text = main_path.read_text(encoding="utf-8")
    text, n1 = replace_once(
        text,
        "    if-lez v5, :cond_b1\n\n    .line 623",
        "    goto :cond_b1\n\n    .line 623",
        "startup activation query",
    )
    text, n2 = replace_once(
        text,
        "    if-nez v1, :cond_b3\n\n    invoke-virtual {v5}, Ljava/io/File;->exists()Z",
        "    goto :cond_b4\n\n    invoke-virtual {v5}, Ljava/io/File;->exists()Z",
        "external cancellation marker",
    )
    text, n3 = no_op_method(
        text,
        ".method public final F()V",
        "    .locals 6",
        "activation recheck",
    )
    text, n3b = no_op_method(
        text,
        ".method public final E()V",
        "    .locals 6",
        "activation dialog",
    )
    text, n3d = disable_launches(
        text, "Lmismpos/mis/mismpos/fairact;", "activation error screen launch")
    text, n3e = disable_launches(
        text, "Lmismpos/mis/mismpos/MPOSREG;", "registration screen launch")
    text, n3f = disable_launches(
        text, "Lmismpos/mis/mismpos/yiqckActivity;", "activation check launch")
    text, n3c = remove_early_exit(
        text,
        "    " + LAUNCH_SENTINEL + "\n    nop\n",
        "licence expiry early exit",
    )
    text, n4 = no_op_method(
        text,
        ".method public final O()V",
        "    .locals 3",
        "manual activation launcher",
    )
    text, n5 = replace_once(
        text,
        "    iget-boolean v5, v7, Lmismpos/mis/mismpos/MPOSMainActivity;->G:Z",
        "    const/4 v5, 0x0",
        "registration snackbar",
    )
    text, n6 = no_op_method(
        text,
        ".method public final a0()V",
        "    .locals 3",
        "settings activation launcher",
    )
    text, n7 = no_op_method(
        text,
        ".method public final L()V",
        "    .locals 3",
        "privacy policy launcher",
    )
    text, n8 = no_op_method(
        text,
        ".method public final f0()V",
        "    .locals 3",
        "about screen launcher",
    )
    text, n9 = disable_share_branch(text)
    text, n10 = no_op_method(
        text,
        ".method public final N()V",
        "    .locals 3",
        "update program launcher",
    )
    text, n11 = replace_once(
        text,
        '"https://play.google.com/store/apps/details?id=com.mis.mismpos"',
        '""',
        "update program URL",
    )
    main_path.write_text(text, encoding="utf-8")

    help_path = smali_dir / "help_mpos.smali"
    text = help_path.read_text(encoding="utf-8")
    public_path = root / "res" / "values" / "public.xml"
    public_text = public_path.read_text(encoding="utf-8")
    match = re.search(r'<public type="id" name="buth8" id="(0x[0-9a-fA-F]+)"', public_text)
    if not match:
        raise RuntimeError("help layout: buth8 resource ID not found")
    text, _ = replace_once(
        text,
        "    const p1, 0x7f0900e6\n\n    .line 5",
        "    const p1, %s\n\n    .line 5" % match.group(1),
        "help YouTube resource ID",
    )
    anchor = (
        "    new-instance v0, Lmismpos/mis/mismpos/help_mpos$c;\n\n"
        "    invoke-direct {v0, p0}, Lmismpos/mis/mismpos/help_mpos$c;-><init>(Lmismpos/mis/mismpos/help_mpos;)V\n\n"
        "    invoke-virtual {p1, v0}, Landroid/widget/TextView;->setOnClickListener(Landroid/view/View$OnClickListener;)V\n"
    )
    text, help_launchers = insert_after_once(text, anchor, "\n    return-void\n", "help screen remaining items")
    help_path.write_text(text, encoding="utf-8")

    static_path = smali_dir / "MPOSStatic.smali"
    text = static_path.read_text(encoding="utf-8")
    text, _ = replace_once(
        text,
        '.field public static H:Ljava/lang/String; = "x"',
        '.field public static H:Ljava/lang/String; = "R"',
        "registration mode default",
    )
    static_path.write_text(text, encoding="utf-8")

    for name in ("fairact", "MPOSREG", "MPOSREGUP", "yiqckActivity"):
        path = smali_dir / (name + ".smali")
        text = path.read_text(encoding="utf-8")
        anchor = "    invoke-super {p0, p1}, Landroidx/fragment/app/FragmentActivity;->onCreate(Landroid/os/Bundle;)V\n"
        insertion = "\n    invoke-virtual {p0}, Landroid/app/Activity;->finish()V\n\n    return-void\n"
        text, _ = insert_after_once(text, anchor, insertion, name + " onCreate")
        path.write_text(text, encoding="utf-8")

    launch_methods = {
        "MPOSMainActivity$c.smali": [
            (".method public onClick(Landroid/content/DialogInterface;I)V", "    .locals 1"),
        ],
        "MPOSMainActivity$e.smali": [
            (".method public onClick(Landroid/content/DialogInterface;I)V", "    .locals 1"),
        ],
        "MPOSMainActivity$l.smali": [
            (".method public onClick(Landroid/view/View;)V", "    .locals 2"),
        ],
        "MPOSMainActivity$n.smali": [
            (".method public onClick(Landroid/view/View;)V", "    .locals 2"),
        ],
        "MPOSMainActivity$y.smali": [
            (".method public onClick(Landroid/content/DialogInterface;I)V", "    .locals 1"),
        ],
        "MPOSREG$s.smali": [
            (".method public onClick(Landroid/view/View;)V", "    .locals 3"),
        ],
        "MPOSREGUP$m.smali": [
            (".method public onClick(Landroid/view/View;)V", "    .locals 3"),
        ],
        "backuplist.smali": [
            (".method public final d()V", "    .locals 3"),
        ],
        "Backuptodrive.smali": [
            (".method public final o()V", "    .locals 3"),
        ],
        "PurchasesList.smali": [
            (".method public final x()V", "    .locals 3"),
        ],
        "SaleList.smali": [
            (".method public final H()V", "    .locals 3"),
        ],
        "SaleLists2.smali": [
            (".method public final A()V", "    .locals 3"),
        ],
        "syssetting.smali": [
            (".method public final n()V", "    .locals 3"),
        ],
    }
    launch_patches = 0
    for name, methods in launch_methods.items():
        path = smali_dir / name
        text = path.read_text(encoding="utf-8")
        for signature, locals_line in methods:
            text, count = no_op_method(text, signature, locals_line, name + " " + signature)
            launch_patches += count
        path.write_text(text, encoding="utf-8")

    network_methods = {
        "microfire.smali": [
            (".method public getk(Landroid/content/Context;Ljava/lang/String;Z)V", "    .locals 10"),
        ],
        "microfired.smali": [
            (".method public getav(Landroid/content/Context;Ljava/lang/String;Z)V", "    .locals 6"),
            (".method public getk(Landroid/content/Context;Ljava/lang/String;Z)V", "    .locals 10"),
        ],
    }
    for name, methods in network_methods.items():
        path = smali_dir / name
        text = path.read_text(encoding="utf-8")
        for signature, locals_line in methods:
            text, _ = no_op_method(text, signature, locals_line, name + " " + signature)
        path.write_text(text, encoding="utf-8")

    service_path = smali_dir / "MPOSService.smali"
    text = service_path.read_text(encoding="utf-8")
    anchor = ".method public onStartCommand(Landroid/content/Intent;II)I\n    .locals 3\n"
    text, _ = insert_after_once(text, anchor, "\n    return p2\n", "license service")
    service_path.write_text(text, encoding="utf-8")

    receiver_path = smali_dir / "NetworkStateChecker.smali"
    text = receiver_path.read_text(encoding="utf-8")
    anchor = ".method public onReceive(Landroid/content/Context;Landroid/content/Intent;)V\n    .locals 6\n"
    text, _ = insert_after_once(text, anchor, "\n    return-void\n", "network license receiver")
    receiver_path.write_text(text, encoding="utf-8")

    print("Patched %d license flag reads, %d navigation items, %d screen launchers, %d privacy URLs, %d update links, and %d help screens." % (
        field_reads, menu_items, launch_patches, privacy_urls, n11, help_launchers))
    print("Simplified %d help layout." % help_layouts)
    print("Added %d discount labels, %d discount IDs, %d discount layout changes, and %d discount selectors." % (
        discount_strings, discount_ids, discount_layouts, discount_bindings))
    print("Patched %d sales and %d purchase discount watchers." % (
        sale_discount_watchers, purchase_discount_watchers))
    print("Added %d support drawables and %d support click handlers." % (
        support_assets, support_methods))
    print("Removed %d smali files, %d layouts and %d manifest entries for the purchase screens." % (
        purchase_files, purchase_layouts, purchase_manifest))
    print("Reopened %d sections, redirected %d references, data clearing gate=%d." % (
        reopened_sections, purchase_refs, purchase_gate))
    print("Activation dialog=%d, expiry early exit=%d, screen launches=%d." % (
        n3b, n3c, n3d + n3e + n3f))
    print("Patched project: %s" % root)
    return 0


if __name__ == "__main__":
    sys.exit(main())
