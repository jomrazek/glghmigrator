package org.jboss.pnc.glghmigrator.gh;

import org.apache.commons.io.FileUtils;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.gitlab4j.api.models.Project;
import org.jboss.pnc.glghmigrator.Migrator;
import org.jboss.pnc.glghmigrator.utis.Constants;
import org.jboss.pnc.glghmigrator.utis.Utils;
import org.kohsuke.github.GHOrganization;
import org.kohsuke.github.GHRepository;
import org.kohsuke.github.GitHub;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.Map;

public class Github {

    private static final Logger log = LoggerFactory.getLogger(Github.class);

    private GitHub gitHub;

    private String ghLogin;
    private String ghToken;

    private GHOrganization org;

    public Github(String ghLogin, String ghToken, String orgName) {
        try {
            this.gitHub = GitHub.connectToEnterpriseWithOAuth(Constants.GH_API_URL, ghLogin, ghToken);
            this.org = gitHub.getOrganization(orgName);
            this.ghLogin = ghLogin;
            this.ghToken = ghToken;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        this.org = org;
    }

    public void migrateGLProject(Project project, String ghName, String folderName, boolean longClone) throws IOException {
        GHRepository ghRepo = org.getRepository(ghName);
        //log.error(ghRepo.getHtmlUrl().toString());
        if (ghRepo == null) {
            log.debug("Starting clone: {}", project.getPath());
            Git git = new Utils().cloneGLWithGitProcess(project, folderName, longClone);
            if (git == null) {
                throw new RuntimeException("Failed, git is null " + project.getPathWithNamespace());
            }
            log.debug("Checking if empty repo {}", project.getPath());
            boolean repoEmpty = new Utils().isRepoEmpty(git);
            createGithubRepoAndPush(ghName, project, git, repoEmpty);
            FileUtils.deleteDirectory(new File(folderName));
        } else {
            Migrator.addRepoToMigratedRepos(project,ghRepo,false);
            log.info("Skipping existing GH project {}", project.getPath());
        }
    }


    public void createGithubRepoAndPush(String ghRepoName, Project project, Git clonedGit, boolean emptyRepo) throws IOException {

        GHRepository ghRepository = null;
        try {
            if (org.getRepository(ghRepoName) == null) {
                log.info("Creating GH repository {}", ghRepoName);
                ghRepository = org.createRepository(ghRepoName).create();
                if (!emptyRepo) {
                    log.info("Running PUSH to repository: {}", ghRepoName);
                    pushToGithub( clonedGit, ghRepository.getHtmlUrl());
                }
                Migrator.addRepoToMigratedRepos(project,ghRepository,false);
            } else {
                log.info("Repository exists, skipping: {}", ghRepoName);
            }
        } catch (IOException e) {
            log.error("Error while creating repository: {} , error: {}", project.getPathWithNamespace(), e.getStackTrace());
        }
    }

    /**
     * Add GH remote to existing git repository and push repository
     *
     * @param git
     * @param ghUrl
     */
    public void pushToGithub(Git git, URL ghUrl) {
        try {
            git.remoteAdd().setName("github").setUri(new URIish(ghUrl)).call();
        } catch (GitAPIException e) {
            throw new RuntimeException("Failed to add remote for " + ghUrl + "... " + e);
        }
        log.debug("Remote {} added,pushing to github", ghUrl.getPath());
        try {
            git.push().setRemote("github").setPushAll().setPushTags().setForce(true).setCredentialsProvider(new UsernamePasswordCredentialsProvider(ghLogin, ghToken)).call();
        } catch (GitAPIException e) {
            throw new RuntimeException("Failed to push to github for " + ghUrl + "... " + e);
        }
        log.debug("Push completed for {}", ghUrl.getPath());
    }

    /**
     * THIS WILL REMOVE ALL REPOSITORIES in specified GH organization. Method intended for testing. USE WITH CAUTION!!!
     *
     * @throws IOException
     */
    public void removeAllGitHubRepos(String orgId) {
        try {
            Map<String, GHRepository> allRepos = org.getRepositories();
            for (GHRepository repo : allRepos.values()) {
                if (!repo.getName().equals("akridl-pnc-api") && !repo.getName().equals("akridl-mvn-empty")) {
                    log.info("removing {}", repo.getName());
                    repo.delete();
                } else {
                    log.info("NOT removing {}", repo.getName());
                }
            }
            log.info("Removing ./tmp/");
            File file = new File("./tmp/");
            FileUtils.deleteDirectory(file);
        } catch (IOException e) {
            log.error("Removal of all repos failed: ", e);
        }
    }

    public void removeSpecificGitHubRepo(String repositoryName) throws IOException {
        GHRepository ghRepository = org.getRepository(repositoryName);
        log.info("Removing {}", ghRepository.getHtmlUrl());
        ghRepository.delete();
    }

}
