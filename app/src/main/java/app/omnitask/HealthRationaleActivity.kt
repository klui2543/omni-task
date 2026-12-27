package app.omnitask

import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import app.omnitask.model.tr

/**
 * What Health Connect shows when it asks why Omni wants to read health data (it will not ask without this screen): what
 * each of the two switches reads, what for, and where it goes.
 */
class HealthRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        setContentView(
            ScrollView(this).apply {
                addView(
                    TextView(this@HealthRationaleActivity).apply {
                        setPadding(pad, pad, pad, pad)
                        textSize = 16f
                        text = tr(
                            "Omni อ่านจาก Health Connect ตามสวิตช์ 2 ตัวในการตั้งค่า (ปิดไว้ก่อนทั้งคู่)\n\n" +
                                "1. อ่านเวลาตื่นและนอนจากนาฬิกา: อ่านเฉพาะการนอน ย้อนหลัง 15 วัน ให้ตารางวันนี้เริ่มหลังเวลาตื่นจริง ข้อมูลอยู่ในมือถือเครื่องนี้ ไม่เขียนลงโน้ต\n\n" +
                                "2. บันทึกการวิ่งจากนาฬิกา: อ่านการวิ่ง ระยะ ชีพจร ชีพจรขณะพัก จังหวะก้าว การนอน น้ำหนัก และไขมันในร่างกาย ย้อนหลังไม่เกิน 30 วัน แม้ตอนไม่ได้เปิดแอป แล้วเขียนเป็นตารางลงโน้ตใน vault ของคุณ โน้ตจึงไปทุกที่ที่ vault ซิงก์ไป\n\n" +
                                "เลิกได้ทุกเมื่อ: ปิดสวิตช์นั้น หรือถอนสิทธิ์ใน Health Connect",
                            "Omni reads Health Connect for two switches in its settings, both off at first.\n\n" +
                                "1. Wake and bed times from the watch: sleep only, the last 15 days, so today's plan starts after you really woke. It stays on this phone and is not written to your notes.\n\n" +
                                "2. Log runs from the watch: runs, distance, heart rate, resting heart rate, cadence, sleep, weight and body fat, up to the last 30 days, also while the app is closed, written as tables into a note in your vault. The note goes wherever your vault syncs.\n\n" +
                                "Stop any time: turn that switch off, or remove the permission in Health Connect.",
                        )
                    },
                )
            },
        )
    }
}
