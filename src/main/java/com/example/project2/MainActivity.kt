package com.example.project2

import android.app.Application
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.room.*
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query as FirestoreQuery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import java.util.Locale
import kotlin.math.sqrt

// ==============================================================================
// 1. Material 3 主题配色 (继承 Project 1 活力亮绿设计)
// ==============================================================================
val FitPrimary = Color(0xFF00C853)           // 活力亮绿
val FitOnPrimary = Color.White
val FitSecondary = Color(0xFFF57F17)         // 暖橙黄
val FitTertiary = Color(0xFF0288D1)          // 清新天蓝 (用于计算器)
val FitPurple = Color(0xFF7B1FA2)            // 优雅紫 (用于 API 与云端社区)
val FitTeal = Color(0xFF00897B)              // 运动青 (用于硬件传感器)
val FitBackground = Color.White              // 洁白背景
val FitSurface = Color(0xFFF5F5F5)           // 浅灰 Card 背景
val FitSurfaceVariant = Color(0xFFE8F5E9)    // 薄荷浅绿 Card 背景

@Composable
fun FitTrackProject2Theme(content: @Composable () -> Unit) {
    val lightColorScheme = lightColorScheme(
        primary = FitPrimary,
        onPrimary = FitOnPrimary,
        secondary = FitSecondary,
        tertiary = FitTertiary,
        background = FitBackground,
        onBackground = Color(0xFF212121),
        surface = FitSurface,
        onSurface = Color(0xFF212121),
        surfaceVariant = FitSurfaceVariant
    )
    MaterialTheme(colorScheme = lightColorScheme, content = content)
}

// ==============================================================================
// 2. Pillar 1: Local Persistence (Room Database)
// ==============================================================================
@Entity(tableName = "workout_table")
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val category: String,
    val details: String,
    val durationMinutes: Int,
    val studentMatric: String = "a206207"
)

@Dao
interface WorkoutDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(workout: WorkoutEntity)

    @Delete
    suspend fun delete(workout: WorkoutEntity)

    @Query("SELECT * FROM workout_table ORDER BY id DESC")
    fun getAllWorkouts(): Flow<List<WorkoutEntity>>
}

@Database(entities = [WorkoutEntity::class], version = 1, exportSchema = false)
abstract class FitTrackDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao

    companion object {
        @Volatile
        private var INSTANCE: FitTrackDatabase? = null

        fun getDatabase(context: Context): FitTrackDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    FitTrackDatabase::class.java,
                    "fittrack_project2_db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

class WorkoutRepository(private val workoutDao: WorkoutDao) {
    val allWorkouts: Flow<List<WorkoutEntity>> = workoutDao.getAllWorkouts()
    suspend fun insert(workout: WorkoutEntity) = workoutDao.insert(workout)
    suspend fun delete(workout: WorkoutEntity) = workoutDao.delete(workout)
}

// ==============================================================================
// 3. Pillar 2: Data from the Internet (Retrofit REST API - ZenQuotes)
// ==============================================================================
data class QuoteResponse(
    val q: String, // 名言内容
    val a: String  // 作者
)

interface WellnessQuoteApi {
    @GET("api/random")
    suspend fun getRandomQuote(): List<QuoteResponse>
}

object RetrofitClient {
    private const val BASE_URL = "https://zenquotes.io/"

    val api: WellnessQuoteApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(WellnessQuoteApi::class.java)
    }
}

// ==============================================================================
// 4. Pillar 3: Cloud Integration (Firebase Firestore Model)
// ==============================================================================
data class CommunityWorkout(
    val category: String = "Cardio",
    val details: String = "",
    val durationMinutes: Int = 30,
    val author: String = "a206207",
    val timestamp: Long = System.currentTimeMillis()
)

// ==============================================================================
// 5. Shared UI State & AndroidViewModel
// ==============================================================================
data class FitTrackUiState(
    val studentMatric: String = "a206207",
    val projectName: String = "a206207_DrNorizal_Project2",
    val selectedCategory: String = "Strength",
    val inputDetails: String = "",
    val inputDuration: String = "30",
    // BMI 状态
    val weightKg: String = "65",
    val heightCm: String = "172",
    val latestBmi: String = "21.97",
    val bmiStatus: String = "Healthy Weight",
    // API 名言状态
    val dailyQuote: String = "Tap 'Refresh Quote' to fetch a live wellness quote from API.",
    val quoteAuthor: String = "FitTrack API",
    val isQuoteLoading: Boolean = false,
    // Cloud 状态
    val communityPosts: List<CommunityWorkout> = emptyList(),
    val cloudMessage: String = ""
)

class FitTrackViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: WorkoutRepository
    val workoutList: StateFlow<List<WorkoutEntity>>

    var uiState by mutableStateOf(FitTrackUiState())
        private set

    init {
        val dao = FitTrackDatabase.getDatabase(application).workoutDao()
        repository = WorkoutRepository(dao)
        workoutList = repository.allWorkouts.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
        fetchDailyQuote()
        listenToCommunityFeed()
    }

    // --- 表单 & 本地 Room DB 操作 ---
    fun updateSelectedCategory(category: String) {
        uiState = uiState.copy(selectedCategory = category)
    }

    fun updateInputDetails(details: String) {
        uiState = uiState.copy(inputDetails = details)
    }

    fun updateInputDuration(duration: String) {
        uiState = uiState.copy(inputDuration = duration)
    }

    fun addWorkoutToRoom(onSuccess: () -> Unit) {
        if (uiState.inputDetails.isBlank()) return
        val mins = uiState.inputDuration.toIntOrNull() ?: 30
        val record = WorkoutEntity(
            category = uiState.selectedCategory,
            details = uiState.inputDetails.trim(),
            durationMinutes = mins,
            studentMatric = uiState.studentMatric
        )
        viewModelScope.launch {
            repository.insert(record)
            uiState = uiState.copy(inputDetails = "")
            onSuccess()
        }
    }

    fun saveSensorStepsToRoom(steps: Int) {
        val record = WorkoutEntity(
            category = "Cardio",
            details = "Sensor Walk: $steps detected steps",
            durationMinutes = (steps / 20).coerceAtLeast(1),
            studentMatric = uiState.studentMatric
        )
        viewModelScope.launch {
            repository.insert(record)
        }
    }

    fun deleteWorkoutFromRoom(workout: WorkoutEntity) {
        viewModelScope.launch {
            repository.delete(workout)
        }
    }

    // --- BMI 计算器 ---
    fun updateWeight(weight: String) { uiState = uiState.copy(weightKg = weight) }
    fun updateHeight(height: String) { uiState = uiState.copy(heightCm = height) }

    fun calculateAndSaveBmi() {
        val w = uiState.weightKg.toFloatOrNull()
        val hCm = uiState.heightCm.toFloatOrNull()
        if (w != null && hCm != null && hCm > 0f) {
            val hMeter = hCm / 100f
            val bmi = w / (hMeter * hMeter)
            val status = when {
                bmi < 18.5f -> "Underweight"
                bmi < 25.0f -> "Healthy Weight"
                bmi < 30.0f -> "Overweight"
                else -> "Obese"
            }
            uiState = uiState.copy(
                latestBmi = String.format(Locale.US, "%.2f", bmi),
                bmiStatus = status
            )
        }
    }

    // --- REST API 调用 (Retrofit) ---
    fun fetchDailyQuote() {
        viewModelScope.launch {
            uiState = uiState.copy(isQuoteLoading = true)
            try {
                val response = RetrofitClient.api.getRandomQuote()
                if (response.isNotEmpty()) {
                    uiState = uiState.copy(
                        dailyQuote = response[0].q,
                        quoteAuthor = response[0].a,
                        isQuoteLoading = false
                    )
                }
            } catch (e: Exception) {
                uiState = uiState.copy(
                    dailyQuote = "Health is a state of complete harmony of the body, mind, and spirit. (Offline fallback)",
                    quoteAuthor = "B.K.S. Iyengar",
                    isQuoteLoading = false
                )
            }
        }
    }

    // --- Firebase Firestore 云端同步 ---
    fun shareWorkoutToCloud(workout: WorkoutEntity) {
        try {
            val db = FirebaseFirestore.getInstance()
            val post = CommunityWorkout(
                category = workout.category,
                details = workout.details,
                durationMinutes = workout.durationMinutes,
                author = workout.studentMatric,
                timestamp = System.currentTimeMillis()
            )
            db.collection("community_workouts")
                .add(post)
                .addOnSuccessListener {
                    uiState = uiState.copy(cloudMessage = "Shared '${workout.details}' to Firebase Cloud!")
                }
                .addOnFailureListener { e ->
                    uiState = uiState.copy(cloudMessage = "Cloud error: ${e.message}")
                }
        } catch (e: Exception) {
            uiState = uiState.copy(cloudMessage = "Firebase not configured yet (add google-services.json).")
        }
    }

    private fun listenToCommunityFeed() {
        try {
            val db = FirebaseFirestore.getInstance()
            db.collection("community_workouts")
                .orderBy("timestamp", FirestoreQuery.Direction.DESCENDING)
                .limit(20)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    val list = snapshot.documents.mapNotNull { it.toObject(CommunityWorkout::class.java) }
                    uiState = uiState.copy(communityPosts = list)
                }
        } catch (_: Exception) {
            // 尚未配置 google-services.json 时静默跳过，避免闪退
        }
    }
}

// ==============================================================================
// 6. Activity & 7-Screen Navigation Routes
// ==============================================================================
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FitTrackProject2Theme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    FitTrackProject2Navigation()
                }
            }
        }
    }
}

// 7 个独立路由
enum class Project2Screen(val route: String) {
    Home("home"),             // Screen 1: Home Menu
    Input("input"),           // Screen 2: Form Input (Room Insert)
    Calculator("calculator"), // Screen 3: BMI Calculator
    Summary("summary"),       // Screen 4: Room Summary List + Share to Cloud
    Profile("profile"),       // Screen 5: Health Profile & Category Details
    Community("community"),   // Screen 6: Live REST API + Firebase Cloud Feed
    Sensor("sensor")          // Screen 7: Hardware Accelerometer Sensor Tracker
}

@Composable
fun FitTrackProject2Navigation(
    navController: NavHostController = rememberNavController(),
    viewModel: FitTrackViewModel = viewModel()
) {
    val uiState = viewModel.uiState
    val workouts by viewModel.workoutList.collectAsState()

    NavHost(
        navController = navController,
        startDestination = Project2Screen.Home.route
    ) {
        composable(Project2Screen.Home.route) {
            HomeScreen(
                uiState = uiState,
                workouts = workouts,
                onNavigateToInput = { navController.navigate(Project2Screen.Input.route) },
                onNavigateToCalculator = { navController.navigate(Project2Screen.Calculator.route) },
                onNavigateToSummary = { navController.navigate(Project2Screen.Summary.route) },
                onNavigateToProfile = { navController.navigate(Project2Screen.Profile.route) },
                onNavigateToCommunity = { navController.navigate(Project2Screen.Community.route) },
                onNavigateToSensor = { navController.navigate(Project2Screen.Sensor.route) }
            )
        }

        composable(Project2Screen.Input.route) {
            LogInputScreen(
                uiState = uiState,
                onCategorySelect = { viewModel.updateSelectedCategory(it) },
                onInputChange = { viewModel.updateInputDetails(it) },
                onDurationChange = { viewModel.updateInputDuration(it) },
                onSubmit = {
                    viewModel.addWorkoutToRoom {
                        navController.navigate(Project2Screen.Summary.route) {
                            popUpTo(Project2Screen.Home.route)
                        }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Project2Screen.Calculator.route) {
            CalculatorScreen(
                uiState = uiState,
                onWeightChange = { viewModel.updateWeight(it) },
                onHeightChange = { viewModel.updateHeight(it) },
                onCalculate = { viewModel.calculateAndSaveBmi() },
                onNavigateToProfile = { navController.navigate(Project2Screen.Profile.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Project2Screen.Summary.route) {
            SummaryListScreen(
                workouts = workouts,
                cloudMessage = uiState.cloudMessage,
                onDeleteRecord = { viewModel.deleteWorkoutFromRoom(it) },
                onShareToCloud = { viewModel.shareWorkoutToCloud(it) },
                onNavigateToInput = { navController.navigate(Project2Screen.Input.route) },
                onNavigateToCommunity = { navController.navigate(Project2Screen.Community.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Project2Screen.Profile.route) {
            ProfileDetailScreen(
                uiState = uiState,
                workouts = workouts,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Project2Screen.Community.route) {
            CommunityFeedScreen(
                uiState = uiState,
                onRefreshQuote = { viewModel.fetchDailyQuote() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Project2Screen.Sensor.route) {
            SensorTrackerScreen(
                onSaveStepsToRoom = { steps ->
                    viewModel.saveSensorStepsToRoom(steps)
                    navController.navigate(Project2Screen.Summary.route) {
                        popUpTo(Project2Screen.Home.route)
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }
    }
}

// ==============================================================================
// 7. 七个页面 UI 实现
// ==============================================================================

// ---------------- Screen 1: HomeScreen ----------------
@Composable
fun HomeScreen(
    uiState: FitTrackUiState,
    workouts: List<WorkoutEntity>,
    onNavigateToInput: () -> Unit,
    onNavigateToCalculator: () -> Unit,
    onNavigateToSummary: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToCommunity: () -> Unit,
    onNavigateToSensor: () -> Unit
) {
    val scrollState = rememberScrollState()
    val totalMinutes = workouts.sumOf { it.durationMinutes }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(scrollState)
            .padding(16.dp)
    ) {
        TopBarSection(uiState.studentMatric, uiState.projectName)
        Spacer(modifier = Modifier.height(14.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatItem("${workouts.size}", "Room Logs")
                StatItem("$totalMinutes min", "Active Time")
                StatItem(uiState.latestBmi, "Current BMI")
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
        Text("7-Screen Connected Features", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF212121))
        Spacer(modifier = Modifier.height(10.dp))

        MenuNavigationCard("➕ 1. Log Workout (Room DB)", "Save offline to local SQLite database", "Input", FitPrimary, FitSurfaceVariant, onNavigateToInput)
        Spacer(modifier = Modifier.height(10.dp))
        MenuNavigationCard("🧮 2. BMI & Health Calculator", "Calculate BMI & sync to Health Profile", "Calc", FitTertiary, FitSurface, onNavigateToCalculator)
        Spacer(modifier = Modifier.height(10.dp))
        MenuNavigationCard("📋 3. Room Summary & Cloud", "View ${workouts.size} local logs & share to Firebase", "List", FitSecondary, FitSurface, onNavigateToSummary)
        Spacer(modifier = Modifier.height(10.dp))
        MenuNavigationCard("👤 4. Health Profile & Details", "BMI status & 4 expandable categories", "Profile", FitPrimary, FitSurface, onNavigateToProfile)
        Spacer(modifier = Modifier.height(10.dp))
        MenuNavigationCard("🌐 5. API Quote & Cloud Feed", "Live Retrofit REST API & Firebase community", "Cloud", FitPurple, FitSurface, onNavigateToCommunity)
        Spacer(modifier = Modifier.height(10.dp))
        MenuNavigationCard("📱 6. Accelerometer Tracker", "Hardware sensor live motion & step counter", "Sensor", FitTeal, FitSurface, onNavigateToSensor)
    }
}

@Composable
private fun StatItem(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(text = label, color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp)
    }
}

// ---------------- Screen 2: LogInputScreen (Room Insert) ----------------
@Composable
fun LogInputScreen(
    uiState: FitTrackUiState,
    onCategorySelect: (String) -> Unit,
    onInputChange: (String) -> Unit,
    onDurationChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState()).imePadding().padding(16.dp)
    ) {
        ScreenHeaderBar("Log Workout (Room DB)", onBack)
        Spacer(modifier = Modifier.height(20.dp))
        Text("1. Select Workout Category:", color = Color(0xFF616161), fontWeight = FontWeight.Medium)
        Spacer(modifier = Modifier.height(8.dp))
        CategorySelectorSection(uiState.selectedCategory, onCategorySelect)
        Spacer(modifier = Modifier.height(20.dp))
        OutlinedTextField(
            value = uiState.inputDetails,
            onValueChange = onInputChange,
            label = { Text("Workout Description (e.g., 5km Jogging)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedTextField(
            value = uiState.inputDuration,
            onValueChange = onDurationChange,
            label = { Text("Duration (Minutes)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onSubmit,
            enabled = uiState.inputDetails.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = FitPrimary),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Save to Room DB & View List ➔", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------- Screen 3: CalculatorScreen ----------------
@Composable
fun CalculatorScreen(
    uiState: FitTrackUiState,
    onWeightChange: (String) -> Unit,
    onHeightChange: (String) -> Unit,
    onCalculate: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState()).imePadding().padding(16.dp)
    ) {
        ScreenHeaderBar("BMI Calculator", onBack)
        Spacer(modifier = Modifier.height(16.dp))
        OutlinedTextField(
            value = uiState.weightKg,
            onValueChange = onWeightChange,
            label = { Text("Weight (kg)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = uiState.heightCm,
            onValueChange = onHeightChange,
            label = { Text("Height (cm)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onCalculate,
            colors = ButtonDefaults.buttonColors(containerColor = FitTertiary),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Calculate & Sync BMI", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(20.dp))
        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = FitSurfaceVariant), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Calculated BMI", color = Color(0xFF616161), fontSize = 13.sp)
                Text(uiState.latestBmi, color = FitPrimary, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Surface(shape = RoundedCornerShape(20.dp), color = FitPrimary) {
                    Text(uiState.bmiStatus, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp))
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        OutlinedButton(onClick = onNavigateToProfile, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
            Text("Verify in Health Profile ➔", fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------- Screen 4: SummaryListScreen (Room List + Share to Firebase) ----------------
@Composable
fun SummaryListScreen(
    workouts: List<WorkoutEntity>,
    cloudMessage: String,
    onDeleteRecord: (WorkoutEntity) -> Unit,
    onShareToCloud: (WorkoutEntity) -> Unit,
    onNavigateToInput: () -> Unit,
    onNavigateToCommunity: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        ScreenHeaderBar("Room Summary (${workouts.size})", onBack)
        Spacer(modifier = Modifier.height(12.dp))

        if (cloudMessage.isNotBlank()) {
            Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFEDE7F6), modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Text(cloudMessage, color = FitPurple, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(10.dp))
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onNavigateToInput, colors = ButtonDefaults.buttonColors(containerColor = FitPrimary), modifier = Modifier.weight(1f)) {
                Text("➕ Add Log", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            Button(onClick = onNavigateToCommunity, colors = ButtonDefaults.buttonColors(containerColor = FitPurple), modifier = Modifier.weight(1f)) {
                Text("☁️ Cloud Feed", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
        Spacer(modifier = Modifier.height(14.dp))

        if (workouts.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = FitSurface)) {
                Text("No offline workouts in Room DB yet.", color = Color.Gray, modifier = Modifier.padding(20.dp))
            }
        } else {
            workouts.forEach { record ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    colors = CardDefaults.cardColors(containerColor = FitSurface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = RoundedCornerShape(6.dp), color = FitSurfaceVariant) {
                                    Text("[ID:${record.id}] ${record.category}", color = FitPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("${record.durationMinutes} min", color = FitSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            TextButton(onClick = { onDeleteRecord(record) }) {
                                Text("Delete", color = Color(0xFFD32F2F), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(record.details, color = Color(0xFF212121), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(onClick = { onShareToCloud(record) }, modifier = Modifier.height(34.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)) {
                            Text("☁️ Share to Community Cloud", color = FitPurple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Screen 5: ProfileDetailScreen ----------------
@Composable
fun ProfileDetailScreen(
    uiState: FitTrackUiState,
    workouts: List<WorkoutEntity>,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        ScreenHeaderBar("Health Profile", onBack)
        Spacer(modifier = Modifier.height(16.dp))
        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = FitSurfaceVariant), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Student Athlete (${uiState.studentMatric})", color = FitPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text("• Height: ${uiState.heightCm} cm | Weight: ${uiState.weightKg} kg", fontSize = 13.sp)
                Text("• Synced BMI: ${uiState.latestBmi} (${uiState.bmiStatus})", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("• Saved Room Logs: ${workouts.size}", fontSize = 13.sp)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        val descriptions = mapOf(
            "Strength" to "Includes bench press, squats, and deadlifts for building raw power.",
            "Yoga" to "Focuses on flexibility, deep breathing, and posture mindfulness.",
            "Cardio" to "High-intensity aerobic training to improve cardiovascular endurance.",
            "Stretching" to "Essential post-workout muscle recovery and joint mobility exercises."
        )
        listOf("Strength", "Yoga", "Cardio", "Stretching").forEach { cat ->
            val matched = workouts.filter { it.category == cat }
            val latest = matched.firstOrNull()?.let { "${it.details} (${it.durationMinutes}m)" } ?: "No record yet"
            ExpandableCategoryCard("$cat (${matched.size} logs)", latest, descriptions[cat] ?: "", cat == uiState.selectedCategory)
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

// ---------------- Screen 6 (NEW): CommunityFeedScreen (REST API + Firebase Cloud) ----------------
@Composable
fun CommunityFeedScreen(
    uiState: FitTrackUiState,
    onRefreshQuote: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        ScreenHeaderBar("API & Cloud Feed", onBack)
        Spacer(modifier = Modifier.height(14.dp))

        // Live REST API Card (ZenQuotes)
        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFF3E5F5)), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("🌐 Daily Wellness Quote (REST API)", color = FitPurple, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton(onClick = onRefreshQuote) {
                        Text(if (uiState.isQuoteLoading) "Loading..." else "Refresh ↻", color = FitPurple, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
                Text("\"${uiState.dailyQuote}\"", fontStyle = FontStyle.Italic, fontSize = 14.sp, color = Color(0xFF212121))
                Spacer(modifier = Modifier.height(4.dp))
                Text("— ${uiState.quoteAuthor}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF616161))
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        Text("☁️ Community Workouts (Firebase Firestore)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF212121))
        Spacer(modifier = Modifier.height(8.dp))

        if (uiState.communityPosts.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = FitSurface)) {
                Text(
                    "No cloud posts yet. Share a workout from Room Summary screen (ensure Firebase google-services.json is configured).",
                    color = Color.Gray,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            uiState.communityPosts.forEach { post ->
                Card(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = FitSurface), shape = RoundedCornerShape(12.dp)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("${post.category} • ${post.durationMinutes} mins", color = FitPurple, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(post.details, color = Color(0xFF212121), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Shared by: ${post.author}", color = Color(0xFF757575), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

// ---------------- Screen 7 (NEW): SensorTrackerScreen (Hardware Accelerometer) ----------------
@Composable
fun SensorTrackerScreen(
    onSaveStepsToRoom: (Int) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var accelX by remember { mutableFloatStateOf(0f) }
    var accelY by remember { mutableFloatStateOf(0f) }
    var accelZ by remember { mutableFloatStateOf(0f) }
    var magnitude by remember { mutableFloatStateOf(0f) }
    var stepCount by remember { mutableIntStateOf(0) }
    var lastStepTime by remember { mutableLongStateOf(0L) }

    // 注册与反注册硬件加速度计监听器 (Lifecycle-aware DisposableEffect)
    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                event?.let {
                    accelX = it.values[0]
                    accelY = it.values[1]
                    accelZ = it.values[2]
                    val currentMag = sqrt(accelX * accelX + accelY * accelY + accelZ * accelZ)
                    magnitude = currentMag
                    val now = System.currentTimeMillis()
                    // 当合加速度超过阈值（手机摇晃/走路）且间隔 > 400ms，计为 1 步
                    if (currentMag > 13.5f && (now - lastStepTime) > 400) {
                        stepCount++
                        lastStepTime = now
                    }
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        accelerometer?.let {
            sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        ScreenHeaderBar("Motion Sensor Tracker", onBack)
        Spacer(modifier = Modifier.height(14.dp))
        Text("Shake or walk with your phone to test the hardware Accelerometer sensor in real time:", color = Color(0xFF616161), fontSize = 13.sp)
        Spacer(modifier = Modifier.height(16.dp))

        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFE0F2F1)), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Detected Motion / Steps", color = FitTeal, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text("$stepCount", color = FitTeal, fontSize = 48.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = String.format(Locale.US, "X: %.2f  |  Y: %.2f  |  Z: %.2f", accelX, accelY, accelZ),
                    fontSize = 12.sp,
                    color = Color(0xFF424242)
                )
                Text(
                    text = String.format(Locale.US, "Magnitude: %.2f m/s²", magnitude),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = FitTeal
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { stepCount = 0 }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                Text("Reset Steps", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onSaveStepsToRoom(stepCount) },
                enabled = stepCount > 0,
                colors = ButtonDefaults.buttonColors(containerColor = FitTeal),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Save to Room DB", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ==============================================================================
// 8. 通用辅助组件 (继承自 Project 1)
// ==============================================================================
@Composable
fun TopBarSection(studentMatric: String, projectName: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Project: $projectName", color = FitPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text("FitTrack Club (SDG 3)", color = Color(0xFF212121), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Matric No: $studentMatric", color = Color(0xFF616161), fontSize = 12.sp)
        }
        Box(modifier = Modifier.size(42.dp).background(FitSurfaceVariant, shape = RoundedCornerShape(21.dp)), contentAlignment = Alignment.Center) {
            Text("⚡", fontSize = 20.sp)
        }
    }
}

@Composable
fun ScreenHeaderBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = FitSurfaceVariant, contentColor = Color(0xFF212121))) {
            Text("← Back", fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color(0xFF212121))
    }
}

@Composable
fun MenuNavigationCard(title: String, subtitle: String, badgeText: String, accentColor: Color, containerColor: Color, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = containerColor), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp), shape = RoundedCornerShape(16.dp)) {
        Row(modifier = Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = accentColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, color = Color(0xFF616161), fontSize = 12.sp)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(20.dp), color = accentColor) {
                Text("$badgeText ➔", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
            }
        }
    }
}

@Composable
fun CategorySelectorSection(selectedCategory: String, onCategorySelected: (String) -> Unit) {
    val categories = listOf("Strength", "Yoga", "Cardio", "Stretching")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        categories.forEach { category ->
            val isSelected = (category == selectedCategory)
            Surface(onClick = { onCategorySelected(category) }, shape = RoundedCornerShape(20.dp), color = if (isSelected) FitPrimary else FitSurface) {
                Text(category, color = if (isSelected) Color.White else Color(0xFF616161), fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

@Composable
fun ExpandableCategoryCard(title: String, record: String, description: String, isSelected: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    val rotationState by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "RotationAnimation")

    Card(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth().animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)),
        colors = CardDefaults.cardColors(containerColor = if (isSelected) FitSurfaceVariant else FitSurface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(if (record != "No record yet") FitPrimary else Color.LightGray))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(title, color = Color(0xFF212121), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Latest: $record", color = if (record != "No record yet") FitPrimary else Color.Gray, fontSize = 12.sp)
                    }
                }
                Box(modifier = Modifier.padding(8.dp).rotate(rotationState), contentAlignment = Alignment.Center) {
                    Text("▼", color = Color(0xFF424242), fontSize = 12.sp)
                }
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 0.5.dp)
                Spacer(modifier = Modifier.height(8.dp))
                Text(description, color = Color(0xFF616161), fontSize = 12.sp)
            }
        }
    }
}