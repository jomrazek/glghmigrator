package org.jboss.pnc.glghmigrator;

import org.gitlab4j.api.GitLabApi;
import org.jboss.pnc.glghmigrator.gh.Github;
import org.jboss.pnc.glghmigrator.gl.Gitlab;
import org.jboss.pnc.glghmigrator.utis.Constants;
import org.jboss.pnc.glghmigrator.utis.Repository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.List;

public class App {

    private static final Logger log = LoggerFactory.getLogger(App.class);


    public static void main(String[] args) throws URISyntaxException, IOException, InterruptedException {
        log.info("Application started");
        String ghLogin = args[0];
        String ghToken = args[1];
        String glToken = args[2];
        String org = args[3];
        int numThreads = 10;
        try {
            numThreads = Integer.parseInt(args[4]);
            log.info("Number of threads: {}", numThreads);
        } catch (Exception e) {
            log.error("Not setting the thread number, using default 10.");
        }
        Github github = null;
        Gitlab gitlab = null;

        if(org.equals("PROD")) {
            github = new Github(ghLogin, ghToken, Constants.GH_ORG_PROD);
            gitlab = new Gitlab(new GitLabApi(Constants.GL_API_URL, glToken), Constants.GL_PROD_GROUPID);
        } if(org.equals("STAGE")) {
            github = new Github(ghLogin, ghToken, Constants.GH_ORG_STAGE);
            gitlab = new Gitlab(new GitLabApi(Constants.GL_API_URL, glToken), Constants.GL_STAGE_GROUPID);
        } if(org.equals("INT")) {
            github = new Github(ghLogin, ghToken, Constants.GH_ORG_INTERNAL);
            gitlab = new Gitlab(new GitLabApi(Constants.GL_API_URL, glToken), Constants.GL_INTERNAL_GROUPID);
        } if(org.equals("ORG")) {
            try{
                int glGroup = Integer.parseInt(args[5]);
                String ghOrg = args[6];
                gitlab = new Gitlab(new GitLabApi(Constants.GL_API_URL, glToken), glGroup);
                github = new Github(ghLogin, ghToken, ghOrg);
            } catch(Exception e){
                log.error("Wrong arguments: {}", e.getMessage());
            }

        }

        if(github !=null && gitlab != null) {
            //github.removeAllGitHubRepos(Constants.GH_ORG_INTERNAL);

            List<Repository> migratedRepositories = new Migrator().migrate(gitlab, github, numThreads);

            new Verifier().verify(migratedRepositories, github, numThreads);
        }
    }
}