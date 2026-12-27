<img src="https://c8soft.se/ronah/gitlogo.png"/>

# Ronah REST API - REST made super fast and easy

Ronah REST API is a super simple and lightning-fast REST API designed to make your development workflow seamless. Built-in web tests let you verify endpoints instantly, so you can focus on building, not debugging.

Key features include:

Fast and lightweight – minimal setup, maximum speed.

Built-in web tests – test your API directly without extra tools.

Secure by default – supports basic authentication and TLS.

Ronah REST API gives you everything you need for quick, reliable, and secure API development.

# Important:
    You need to compile your project with -parmeters argument for the @Param mapping to work.<br/>
    Maven:
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <version>3.10.1</version>
                <configuration>
                    <compilerArgs>
                        <arg>-parameters</arg>
                    </compilerArgs>
                </configuration>
            </plugin>


# <a href="http://c8soft.se/ronah/javadoc/index.html">Javadoc here..</a>


# Example:

    package com.crazedout.ronah;

    import com.crazedout.ronah.annotation.*;
    import com.crazedout.ronah.request.multipart.MultipartPart;
    import com.crazedout.ronah.request.ContentType;
    import com.crazedout.ronah.request.HttpRequest;
    import com.crazedout.ronah.service.AutoRegisterService;
    import org.json.JSONException;
    import org.json.JSONObject;

    import static com.crazedout.ronah.auth.BasicAuthentication.addUser;

    @SuppressWarnings("unused")
    public class MyRESTService extends AutoRegisterService {

    public MyRESTService(){
        super();
        addUser("falcon","pencil");
    }

    @Override
    public String getName(){
        return "TestService";
    }

    /**
     * Catch all if match not found.
     * If omittet HTTP codes will be returned.
     */
    @CatchAll
    public void catchAll(HttpRequest request){
        String html = "<!DOCTYPE html><html><body><h1>Hello from Ronah Catch all</h1>Register services: "+ Repository.getSize()+"</body></html>";
        request.getResponse().ok(html).send();
    }

    @API(name="Name and age check", description="A GET Name and age check service")
    @GET(path="/index", response="text/text")
    public void getIndex(HttpRequest request, @Param String name, @Param Integer age){
        String response = String.format("Hello %s %s",name,age);
        request.getResponse().ok(response).send();
    }

    @API(name="My handler of Json call", description="Handles a Json payload and returns great things")
    @POST(path="/json", acceptContentType="application/json", useBasicAuth=true, basicAuthRealm="cars")
    public void getIndex(HttpRequest request, @Param JSONObject json){
        try {
            String response = "Hello " + json.toString();
            request.getResponse().ok(response).send();
        }catch(JSONException ex){
            request.getResponse().error(ex.getMessage()).send();
        }
    }

    @API
    @POST(path="/upload", response="text/text", acceptContentType = ContentType.MULTIPART_FORM_DATA)
    public void getRest3(HttpRequest request)  {
        StringBuilder res = new StringBuilder();
        for(MultipartPart part:request.getMultiParts()){
            res.append(part.getHeader("Content-Type")).append("/").
                    append(part.getHeader("Content-Disposition")).append("\n");
        }
        request.getResponse().ok(res.toString()).send();
    }


    @API
    @POST(path="/cors", response="text/text")
    public void getCORS(HttpRequest request, @Param JSONObject json){
            String response = "Hello " + json.toString();
            request.getResponse().ok(response).send();
    }

    @API
    @GET(path="/person/{name}/{date}/{lastDigits}", response = "text/text")
    public void getPath(HttpRequest request, @Param String name, @Param String date, @Param Integer lastDigits){
        String response = "Hello:" + name + " " + date + " " + (lastDigits+1);
        request.getResponse().ok(response).send();
    }

    public static void main(String[] args){

        System.setProperty("ronah.debug","true");
        new MyRESTService();

        /*
            SSL/TLS example,
            System.setProperty("javax.net.ssl.keyStore","ronah_example.jks");
            System.setProperty("javax.net.ssl.keyStorePassword", "mySecretPasswd");
        */

        RonahHttpServer server = new RonahHttpServer();
        server.start(8080);
    }
}
# Test Web API
http://localhost:8080/api 

<img src="https://c8soft.se/ronah/apiimg2.png"/>


